# Bugs and fixes

## 1. Recorded voice time was wrong
Status: fixed

your voice is taken by the app and divided into steps. the amount of time u reocrded for is these steps into 10, because each step is worth ten milliseconds. but the app was multiplying number of steps into 160. these were the tiny sound readings in one step, it shldnt hv counted this.

## 2. Some pitches came out far too low
Status: fixed (tested with generated tones)

My explanation:
ok so the app is basically taking your pitch in cycles. It was supposed to take it in cycles of 1, but instead it used cycles of 3. So, each cycle became 3 times longer, and was thus 3 times too low.
 A pitch of 220 came out as 73.
 this issue was fixed as well, we took cycles of 1.

## 3. Unclear baseline message
Status: fixed

The old message, "Not enough data (2 of 3)", was vague. It didn't
clearly tell the user what to do to see their personal baseline. My new
message says there isn't enough data yet and how many more attempts to
complete.
