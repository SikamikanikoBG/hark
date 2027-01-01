# How Hark decides

1. **Level.** Every half second gets a level in dB. Android asks phone makers to map 90 dB SPL to a fixed value on the source Hark records from, so the figure is roughly the loudness at the phone. It is not a sound meter, and it changes with the distance: keep the phone in the same place.
2. **Does it stand out?** The room's own level is the quietest fifth of the last minute. Only windows 4 dB above it go further.
3. **What is it?** Google's YAMNet, trained on 521 kinds of sound, scores each window. Quiet windows are amplified first. A snoring score of 0.4 or more counts, and 0.15 or more within a stretch of sure snores.
4. **Is it snoring?** A single snore with no other within 15 seconds is taken for a noise. Snores up to 8 seconds apart are one stretch, and the time between them counts as snoring time.
5. **Pauses.** 10 to 90 seconds of silence (nothing 3 dB or more above the room) after at least four snores in the 40 seconds before, ended by a sound that turns into a snore. Any sound in between, known or not, means there was no silence.
6. **Sleep talking.** Speech scoring 0.5 or more in two windows in a row, and 0.8 or more in one. Words up to 10 seconds apart are one episode. Left out: the first 15 minutes (you are still awake), the last 5 (you are getting up), and anything longer than a minute (people or a television). It can be switched off.
7. **You know better.** Play a pause or a talk clip and tap "That's snoring": it moves to the snoring and out of the count.

**Score** = 100 × (0.5 × light + 1 × loud + 1.5 × very loud) / recorded time, at most 100. Light is under 50 dB, very loud from 60 dB.

## What was tested

With [ESC-50](https://github.com/karolpiczak/ESC-50), 2,000 labelled five-second recordings, 40 of them snoring. The clips were turned down to about 57 dB over a noisy room, as from a nightstand:

| | |
|---|---|
| snoring clips recognised | 40 of 40 (33 of 40 without the amplification) |
| other clips with a false snore | 47 of 1,960, most often breathing and chainsaws |

Then a made 36-minute "night" from the same clips went through the whole app: 15 min of snoring, three pauses of 14, 18 and 22 s, and 60 other sounds (coughs, a cat, trains, a crying baby). Hark found 15.3 min, all three pauses (13, 18 and 21 s), and 13 s of false snoring.

Sleep talking was tried the same way in another made night of 42 minutes: six sentences read by real people, 1.5 to 7 s long and 42 to 55 dB at the phone, among snoring and 42 other sounds. Hark kept all six and nothing else, and left out speech in the first and last minutes. These were clear voices. Mumbling, which is how most people talk in their sleep, has **not** been tested.

### 1.2: after the first real night

The first night on a nightstand showed what the made ones had not: in quiet snoring the model misses many breaths, and it takes the start of some for a word. Hark 1.1 counted the missed ones as pauses and the "words" as talking. It was repeated with two field recordings of people snoring, 21 minutes, played at three levels, and with five pauses and six read sentences put into one of them:

| | 1.1 | 1.2 |
|---|---|---|
| pauses in the recordings as they are | 7 | 1 |
| talk in the recordings as they are | 16 | 1 |
| the five pauses put in, loud / quiet snoring | not run | 5 / 2 |
| the six sentences, at 55 / 47 dB | not run | 6 / 5 |

Nights recorded before 1.2 are judged again from their clips when the app is updated. Only the first 40 pauses of a night have a clip; the others are no longer counted.

The threshold was chosen on the same collection, so expect somewhat worse at home. There has been **no** comparison with a sleep laboratory.

## What it cannot do

- Detect apnea. A [study of a snoring app](https://pmc.ncbi.nlm.nih.gov/articles/PMC8304057/) against a sleep recorder found that it measured heavy snoring well and could not detect obstructive events. Quiet breathing that the microphone does not catch looks exactly like a pause.
- Tell two people apart. If the other one snores, that is counted too. The same goes for talking, a radio in the next room or a voice in the street.
