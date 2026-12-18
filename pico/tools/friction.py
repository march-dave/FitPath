"""Seamless sofa-foot friction beds. Python 3, mono PCM, no external recordings."""
from math import cos, exp, pi, sin, sqrt, tanh
from random import Random


def drift(rng, count, step):
    """Interpolated changes in load as the feet travel over uneven flooring."""
    a = rng.random()
    values = []
    while len(values) < count:
        b = rng.random()
        width = rng.randint(step // 2, step * 2)
        for i in range(width):
            u = i / width
            values.append(a + (b - a) * u * u * (3 - 2 * u))
        a = b
    return values


def resonance(rate, hz, width):
    """Damped mode of the floorboards or sofa frame driven by friction."""
    radius = exp(-pi * width / rate)
    angle = 2 * pi * hz / rate
    gain = sin(angle) * sqrt(2 * (1 - radius * radius))
    a, b = 2 * radius * cos(angle), radius * radius
    last = older = 0.0

    def sample(force):
        nonlocal last, older
        older, last = last, force * gain + a * last - b * older
        return last
    return sample


def friction(rate, rug=False):
    rng = Random(496 if rug else 285)
    length, overlap = int(4.8 * rate), rate // 4
    count = length + overlap
    load = drift(rng, count, rate // 5)
    grain = drift(rng, count, rate // 33)
    drag = drift(rng, count, rate // 9)
    # The front and rear feet catch and release independently. Occasional
    # pairs of softer jolts mark plank joints crossing under the two feet.
    slips = [0.] * count
    for hz in (134, 214):
        i = 0
        while i < count:
            grip = drag[i] if hz == 134 else 1 - load[i]
            slips[i] += rng.uniform(.5, 1.18) * (.03 + grip ** 2)
            i += int(rate / hz * rng.uniform(.70, 1.30) / (.72 + .39 * grip + .13 * grain[i]))
    if not rug:
        i = rate // 3
        while i < length:
            for foot in (i, i + rng.randint(rate // 40, rate // 13)):
                slips[foot] += rng.uniform(1.64, 2.45)
            i += rng.randint(rate // 2, rate)

    floor = resonance(rate, 102, 42)
    body = resonance(rate, 175, 52)
    wood = resonance(rate, 348, 82)
    scrape = resonance(rate, 788, 240)
    fibres = resonance(rate, 1630, 1170)
    rasp = resonance(rate, 2620, 1750)
    out = []
    soft = fleck = last = phase = 0.
    for i in range(count):
        # Felt and pile muffle the high-frequency grit and damp stick-slip.
        grit = rng.uniform(-1, 1)
        fleck = .67 * fleck + (rng.uniform(-1, 1) if rng.random() < .052 else 0.)
        soft += .37 * (grit - soft)
        pressure = (.45 + .75 * load[i]) * (.52 + .8 * grain[i])
        drive = pressure * (.033 * soft + .048 * fleck) + slips[i] * (.13 if rug else .74)
        weight = .55 * floor(drive) + .54 * body(drive)
        scuff = .55 * wood(drive) + .29 * scrape(drive)
        brush = fibres(.22 * soft + .08 * fleck) + .06 * rasp(grit)
        # A loaded wooden joint occasionally flexes with a short, rough creak.
        phase += 2*pi/rate * (182 + 153*load[i] + 93*grain[i] + 285*soft)
        creak = (sin(phase) + .48*sin(phase*2) + .28*sin(phase*3)) * max(0, drag[i] - .78)
        value = (.55 if rug else 1.) * weight + .91 * scuff + (.33 if rug else .24) * pressure * brush
        if not rug:
            value += .15 * creak * grain[i]
        # Remove subsonic changes in pressure.
        last += .013 * (value - last)
        out.append(tanh(2.8 * (value - last)))

    # Crossfade the extended tail into the head with constant power.
    for i in range(overlap):
        angle = pi * i / (2 * overlap)
        out[i] = out[i + length] * cos(angle) + out[i] * sin(angle)
    # Start near silence without introducing a dip at the loop boundary.
    start = min(range(1, rate // 200), key=lambda i: abs(out[i]) + abs(out[i-1]))
    return out[start:length] + out[:start]
