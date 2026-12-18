"""A padded frame striking a hollow wall. All times are in seconds."""
from math import exp, sin, tanh, tau
from random import Random


def wall_impact(rate):
    rng = Random(4631)
    samples = [0.] * round(.54 * rate)

    # A broad cluster of damped modes for each surface. The frame speaks
    # first and the wall flexes a few milliseconds later. (Hz, decay, gain)
    wall = [(79, .086, .71), (109, .068, .89), (151, .072, .84), (216, .056, .57)]
    frame = [(178, .048, .89), (287, .039, .91), (416, .030, .74),
             (635, .024, .59), (937, .016, .40), (1453, .012, .26)]

    def knock(start, modes, level, attack, pitch=1.):
        for hz, decay, gain in modes:
            for _ in range(4):
                first = round((start + rng.uniform(0, attack)) * rate)
                phase = rng.uniform(-1.1, 1.1)
                step = tau * hz * pitch * rng.uniform(.87, 1.13) / rate
                envelope = level * gain * rng.uniform(.6, 1.)
                damping = exp(-1 / (decay * rate))
                for i in range(min(round(8 * decay * rate), len(samples) - first)):
                    samples[first+i] += envelope * sin(phase + step*i) * min(1., i/(attack*rate))
                    envelope *= damping

    knock(.002, frame, .95, .0018)
    knock(.005, wall, 1., .004)
    # The joint chatters, then the sofa rocks back onto its feet.
    knock(.039, frame[2:], .26, .001, 1.08)
    knock(.058, frame[2:], .14, .001, .97)
    knock(.124, frame, .26, .002, .9)
    knock(.129, wall, .22, .006)

    # Fabric compresses and shuffles against the wall, dulling the attack.
    fast = slow = 0.
    for i, value in enumerate(samples):
        t = i / rate
        fast += .43 * (rng.uniform(-1., 1.) - fast)
        slow += .12 * (fast - slow)
        rustle = .9 * exp(-t/.022) + .29 * exp(-abs(t-.118)/.041)
        roughness = (fast - slow) * rustle * min(1., t/.002)
        samples[i] = tanh(.37 * (value + roughness))
    return samples
