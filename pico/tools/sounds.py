"""Build the original FitPath mono PCM cues with Python 3, no audio dependencies."""
from math import exp, pi, sin
from pathlib import Path
from struct import pack
import wave
from friction import friction
from impact import cushion_impact, wall_impact

OUT = Path(__file__).resolve().parents[1] / "src/main/res/raw"
RATE = 24000
TAU = 2 * pi


def write(name, samples, loop=False):
    scale = 25500 / max(abs(x) for x in samples)
    # The friction beds already join seamlessly. Only taper one-shot cues.
    with wave.open(str(OUT / ("fit_" + name + ".wav")), "wb") as sound:
        sound.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        frames = bytearray()
        for i, x in enumerate(samples):
            fade = 1 if loop else min(1, (len(samples) - i - 1) / 480)
            frames.extend(pack("<h", round(x * scale * fade)))
        sound.writeframes(frames)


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
    write("slide", friction(RATE), loop=True)
    write("rug", friction(RATE, rug=True), loop=True)
    write("bump", wall_impact(RATE))
    write("cushion_a", cushion_impact(RATE, 291))
    write("cushion_b", cushion_impact(RATE, 32))
    write("near", bells(.29, [(0, 523.25, 1), (.11, 440, .82)], 24))
    write("measure", bells(.36, [(0, 659.26, .86), (.078, 987.77, .73)], 15))
    write("delivered", bells(.89, [(0, 293.66, .63), (0, 587.33, .68), (.105, 739.99, .71),
                                   (.21, 880, .67), (.315, 1174.66, .56)], 7))
