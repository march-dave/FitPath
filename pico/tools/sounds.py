"""Build the original FitPath mono PCM cues with Python 3, no audio dependencies."""
from math import exp, pi, sin
from pathlib import Path
from random import Random
from struct import pack
import wave

OUT = Path(__file__).resolve().parents[1] / "src/main/res/raw"
RATE = 24000
TAU = 2 * pi


def write(name, samples):
    scale = 25500 / max(abs(x) for x in samples)
    # Taper the tail even for sounds cut before their natural decay.
    with wave.open(str(OUT / ("fit_" + name + ".wav")), "wb") as sound:
        sound.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        sound.writeframes(b"".join(pack("<h", round(x * scale * min(1, (len(samples)-i-1)/480)))
                                   for i, x in enumerate(samples)))


def wood(impact):
    # A felt foot against wood. Two leaky low-pass filters isolate the friction band.
    duration = .28 if impact else .36
    rand = Random(2705)
    low = high = 0
    samples = []
    for i in range(round(RATE * duration)):
        t = i / RATE
        n = rand.uniform(-1, 1)
        high += .35 * (n - high)
        low += .05 * (n - low)
        if impact:
            thud = sin(TAU * (116 * t + .87 * (1 - exp(-40*t)))) * exp(-22*t)
            knock = sin(TAU * 244*t) * exp(-32*t)
            value = (1 - exp(-680*t)) * (thud + .45*knock + (high-low)*exp(-49*t))
        else:
            grain = .67 + .19*sin(TAU*9*t) + .14*sin(TAU*21*t)
            value = (high - low + .28*sin(TAU*(156*t + .65*sin(32*t)))) * grain
            value *= sin(pi * t / duration) ** 1.35
        samples.append(value)
    return samples


def bells(duration, notes, decay):
    # Each partial dies out at its own rate. Offsets are in seconds.
    samples = [0.] * round(RATE * duration)
    for start, hz, strength in notes:
        first = round(start * RATE)
        for i in range(first, len(samples)):
            t = (i - first) / RATE
            phase = TAU * hz * t
            tone = sin(phase) + exp(-14*t) * (.22*sin(2.01*phase) + .08*sin(3.03*phase))
            samples[i] += strength * (1 - exp(-320*t)) * exp(-decay*t) * tone
    return samples


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    write("slide", wood(False))
    write("bump", wood(True))
    write("near", bells(.29, [(0, 523.25, 1), (.11, 440, .82)], 24))
    write("measure", bells(.36, [(0, 659.26, .86), (.078, 987.77, .73)], 15))
    write("delivered", bells(.89, [(0, 293.66, .63), (0, 587.33, .68), (.105, 739.99, .71),
                                   (.21, 880, .67), (.315, 1174.66, .56)], 7))
