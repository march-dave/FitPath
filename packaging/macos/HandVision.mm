// Local AVFoundation/Vision bridge. Only hand coordinates cross into Kotlin.
#import <AVFoundation/AVFoundation.h>
#import <Vision/Vision.h>
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <mutex>

namespace {
using Clock = std::chrono::steady_clock;
// Keep numeric values synchronized with HandCamera.STATES.
enum Stage { Starting, Ready, Denied, Missing, Error, Unavailable };
struct Snapshot {
    Stage stage = Starting;
    int count = 0;
    double hands[6] = {};
    uint64_t sequence = 0;
    Clock::time_point stamp;
};

// Keep blocking session start/stop and successive camera activations serialized.
// Vision inference uses a different serial queue, never the Swing UI thread.
dispatch_queue_t sessionQueue() {
    static dispatch_queue_t queue = dispatch_queue_create("fitpath.camera.session", DISPATCH_QUEUE_SERIAL);
    return queue;
}

bool extract(VNHumanHandPoseObservation *hand, double w, double h, bool mirrored, double *out) {
    auto point = [&](VNHumanHandPoseObservationJointName key) {
        return [hand recognizedPointForJointName:key error:nil];
    };
    VNRecognizedPoint *thumb = point(VNHumanHandPoseObservationJointNameThumbTip);
    VNRecognizedPoint *index = point(VNHumanHandPoseObservationJointNameIndexTip);
    VNRecognizedPoint *near = point(VNHumanHandPoseObservationJointNameIndexMCP);
    VNRecognizedPoint *far = point(VNHumanHandPoseObservationJointNameLittleMCP);
    if (thumb.confidence < .35 || index.confidence < .35 ||
        near.confidence < .25 || far.confidence < .25) return false;

    // Normalize by palm width in pixels to compensate for camera aspect
    // ratio and the distance from the camera. Ignore edge-on/tiny palms.
    auto distance = [&](VNRecognizedPoint *a, VNRecognizedPoint *b) {
        return std::hypot((a.x - b.x) * w, (a.y - b.y) * h);
    };
    const double palm = distance(near, far);
    if (palm < std::max(12.0, .022 * w)) return false;
    const double x = (thumb.x + index.x) * .5;
    const double y = (thumb.y + index.y) * .5;
    const double pinch = distance(thumb, index) / palm;
    if (!std::isfinite(x + y + pinch)) return false;
    // Vision uses a lower-left origin. The app uses a mirrored upper-left one.
    out[0] = std::clamp(mirrored ? x : 1.0 - x, 0.0, 1.0);
    out[1] = std::clamp(1.0 - y, 0.0, 1.0);
    out[2] = pinch;
    return true;
}
}

@interface FPHandInput : NSObject <AVCaptureVideoDataOutputSampleBufferDelegate> {
    std::mutex _lock;
    Snapshot _latest;
    std::atomic_bool _closed;
    AVCaptureSession *_session;
    AVCaptureVideoDataOutput *_video;
    VNDetectHumanHandPoseRequest *_pose;
}
- (void)start;
- (void)close:(Stage)stage;
- (Snapshot)snapshot;
@end

@implementation FPHandInput

- (instancetype)init {
    if ((self = [super init])) _closed.store(false);
    return self;
}

- (void)close:(Stage)stage {
    if (_closed.exchange(true)) return;
    {
        std::lock_guard guard(_lock);
        _latest.stage = stage;
        _latest.count = 0;
        ++_latest.sequence;
    }
    dispatch_async(sessionQueue(), ^{
        [[NSNotificationCenter defaultCenter] removeObserver:self];
        [self->_video setSampleBufferDelegate:nil queue:nullptr];
        [self->_session stopRunning];
        self->_video = nil;
        self->_session = nil;
    });
}

- (void)failed:(NSNotification *)event {
    [self close:Error];
}

- (void)openCamera {
    if (_closed.load()) return;
    AVCaptureDevice *device = [AVCaptureDevice defaultDeviceWithMediaType:AVMediaTypeVideo];
    if (!device) { [self close:Missing]; return; }
    AVCaptureDeviceInput *input = [AVCaptureDeviceInput deviceInputWithDevice:device error:nil];
    _session = [AVCaptureSession new];
    if (!input || ![_session canAddInput:input]) { [self close:Error]; return; }
    [_session addInput:input];
    if ([_session canSetSessionPreset:AVCaptureSessionPreset1280x720])
        _session.sessionPreset = AVCaptureSessionPreset1280x720;
    _video = [AVCaptureVideoDataOutput new];
    _video.alwaysDiscardsLateVideoFrames = YES;
    _video.videoSettings = @{(NSString *)kCVPixelBufferPixelFormatTypeKey: @(kCVPixelFormatType_32BGRA)};
    if (![_session canAddOutput:_video]) { [self close:Error]; return; }
    [_session addOutput:_video];
    _pose = [VNDetectHumanHandPoseRequest new];
    _pose.maximumHandCount = 2;
    [_video setSampleBufferDelegate:self queue:dispatch_queue_create("fitpath.camera.pose", DISPATCH_QUEUE_SERIAL)];
    for (NSNotificationName name in @[AVCaptureSessionRuntimeErrorNotification,
                                      AVCaptureSessionWasInterruptedNotification]) {
        [[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(failed:)
                                                     name:name object:_session];
    }
    if (_closed.load()) return;
    [_session startRunning];
    if (!_session.running) { [self close:Error]; return; }
    std::lock_guard guard(_lock);
    if (_latest.stage == Starting) _latest.stamp = Clock::now();
}

- (void)start {
    // A plain java process has no usage description. Requesting camera access
    // without one can terminate the application on macOS.
    NSString *purpose = [NSBundle.mainBundle objectForInfoDictionaryKey:@"NSCameraUsageDescription"];
    if (!purpose.length) { [self close:Unavailable]; return; }
    dispatch_async(sessionQueue(), ^{
        if (self->_closed.load()) return;
        switch ([AVCaptureDevice authorizationStatusForMediaType:AVMediaTypeVideo]) {
            case AVAuthorizationStatusAuthorized:
                [self openCamera];
                break;
            case AVAuthorizationStatusNotDetermined: {
                [AVCaptureDevice requestAccessForMediaType:AVMediaTypeVideo completionHandler:^(BOOL allowed) {
                    if (allowed) dispatch_async(sessionQueue(), ^{ [self openCamera]; });
                    else [self close:Denied];
                }];
                break;
            }
            default:
                [self close:Denied];
        }
    });
}

- (void)captureOutput:(AVCaptureOutput *)output didOutputSampleBuffer:(CMSampleBufferRef)sample
       fromConnection:(AVCaptureConnection *)connection {
    @autoreleasepool {
        if (_closed.load()) return;
        CVPixelBufferRef image = CMSampleBufferGetImageBuffer(sample);
        if (!image) return;
        VNImageRequestHandler *handler = [[VNImageRequestHandler alloc] initWithCVPixelBuffer:image options:@{}];
        if (![handler performRequests:@[_pose] error:nil]) { [self close:Error]; return; }
        Snapshot frame;
        frame.stage = Ready;
        frame.stamp = Clock::now();
        for (VNHumanHandPoseObservation *hand in _pose.results) {
            if (extract(hand, CVPixelBufferGetWidth(image), CVPixelBufferGetHeight(image),
                        connection.videoMirrored, frame.hands + frame.count * 3)) ++frame.count;
            if (frame.count == 2) break;
        }
        std::lock_guard guard(_lock);
        if (_closed.load()) return;
        frame.sequence = _latest.sequence + 1;
        _latest = frame;
    }
}

- (Snapshot)snapshot {
    {
        std::lock_guard guard(_lock);
        if (_closed.load() || _latest.stamp == Clock::time_point{}) return _latest;
        const auto age = Clock::now() - _latest.stamp;
        if (age > std::chrono::milliseconds(350) && _latest.count) {
            _latest.count = 0;
            ++_latest.sequence;
        }
        if (age < std::chrono::seconds(6)) return _latest;
    }
    [self close:Error];
    std::lock_guard guard(_lock);
    return _latest;
}
@end

extern "C" JNIEXPORT jlong JNICALL Java_fitpath_desktop_HandCamera_nativeStart(JNIEnv *, jobject) {
    @autoreleasepool {
        FPHandInput *input = [FPHandInput new];
        [input start];
        return reinterpret_cast<jlong>((__bridge_retained void *)input);
    }
}

extern "C" JNIEXPORT jdoubleArray JNICALL Java_fitpath_desktop_HandCamera_nativePoll(
        JNIEnv *env, jobject, jlong handle) {
    @autoreleasepool {
        FPHandInput *input = (__bridge FPHandInput *)reinterpret_cast<void *>(handle);
        Snapshot sample;
        if (input) sample = [input snapshot];
        else sample.stage = Unavailable;
        jdouble data[8] = {static_cast<double>(sample.stage), static_cast<double>(sample.sequence)};
        std::copy_n(sample.hands, sample.count * 3, data + 2);
        const int length = 2 + sample.count * 3;
        auto result = env->NewDoubleArray(length);
        if (result) env->SetDoubleArrayRegion(result, 0, length, data);
        return result;
    }
}

extern "C" JNIEXPORT void JNICALL Java_fitpath_desktop_HandCamera_nativeStop(JNIEnv *, jobject, jlong handle) {
    @autoreleasepool {
        FPHandInput *input = (__bridge_transfer FPHandInput *)reinterpret_cast<void *>(handle);
        [input close:Unavailable];
    }
}
