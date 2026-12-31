# How Hark decides

1. **Level.** Every half second gets a level in dB. Android asks phone makers to map 90 dB SPL to a fixed value on the source Hark records from, so the figure is roughly the loudness at the phone. It is not a sound meter, and it changes with the distance: keep the phone in the same place.
2. **Does it stand out?** The room's own level is the quietest fifth of the last minute. Only windows 4 dB above it go further.
3. **What is it?** Google's YAMNet, trained on 521 kinds of sound, scores each window. Quiet windows are amplified first. A snoring score of 0.4 or more counts.
4. **Is it snoring?** A single snore with no other within 15 seconds is taken for a noise. Snores up to 8 seconds apart are one stretch, and the time between them counts as snoring time.
5. **Pauses.** 10 to 90 seconds without a snore, after at least four snores in the 40 seconds before, ended by another snore, and with no movement or audible breathing in between.

**Score** = 100 × (0.5 × light + 1 × loud + 1.5 × very loud) / recorded time, at most 100. Light is under 50 dB, very loud from 60 dB.

## What was tested

With [ESC-50](https://github.com/karolpiczak/ESC-50), 2,000 labelled five-second recordings, 40 of them snoring. The clips were turned down to about 57 dB over a noisy room, as from a nightstand:

| | |
|---|---|
| snoring clips recognised | 40 of 40 (33 of 40 without the amplification) |
| other clips with a false snore | 47 of 1,960, most often breathing and chainsaws |

Then a made 36-minute "night" from the same clips went through the whole app: 15 min of snoring, three pauses of 14, 18 and 22 s, and 60 other sounds (coughs, a cat, trains, a crying baby). Hark found 15.3 min, all three pauses (13, 18 and 21 s), and 13 s of false snoring.

The threshold was chosen on the same collection, so expect somewhat worse at home. There has been **no** comparison with a sleep laboratory.

## What it cannot do

- Detect apnea. A [study of a snoring app](https://pmc.ncbi.nlm.nih.gov/articles/PMC8304057/) against a sleep recorder found that it measured heavy snoring well and could not detect obstructive events. Quiet breathing that the microphone does not catch looks exactly like a pause.
- Tell two people apart. If the other one snores, that is counted too.
