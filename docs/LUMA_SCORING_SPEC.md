# Luma Scoring, Mascot and Monthly Wrap: Specification

## 1. Time windows

- **Sleep is not scored.** Scoring covers the waking window, **10:00 to 23:00** (780 minutes).
- Minutes after "now" on today's date are not scored yet.
- A day is a calendar date. Days before the first day you ever tracked are excluded from monthly averages, so they don't count as zero.

## 2. Activity states and points

Each waking minute gets exactly one state. Points are per minute, shown here per hour.

| State | What it covers | Points per hour |
|---|---|---|
| PRODUCTIVE | study, lectures, exams, assignments, deadlines, personal tasks, projects, reading, books, Bytewise sessions. Planned and unplanned count the same. | +60 |
| PLANNED_LEISURE | scheduled movies or series that you completed | +15 |
| CARE | meals, exercise, travel, rest, custom events, diary | 0 |
| UNPLANNED_LEISURE | movies or series logged through freestyle without a schedule | -15 |
| WASTED | freestyle doomscrolling, social media, "did nothing" | -21 |
| UNRECORDED | blank time, freestyle with no category, a scheduled block you did not complete | -21 |

Why WASTED and UNRECORDED match: a logged wasted hour must never cost more than a blank hour. If it did, you would gain by hiding it.

Why UNPLANNED_LEISURE costs less than UNRECORDED: logging it is honest, so it is better than blank time.

### Overlaps

When two items cover the same minute, the higher state wins, in this order: PRODUCTIVE, PLANNED_LEISURE, CARE, UNPLANNED_LEISURE, WASTED, UNRECORDED. A minute is never counted twice.

## 3. Daily score (0 to 100)

1. Add up the points for every waking minute. This is **earned**, and it can be negative.
2. Divide by the **target**: 480 points, which is 8 productive hours.
3. Multiply by 100, round, and keep the result between 0 and 100.

**Score = clamp(round(earned / 480 × 100), 0, 100)**

- 8 productive hours with nothing else = 100.
- Extra productive hours earn nothing above 100.
- Wasting time still lowers the score, even on a day that reaches 100 without it.
- For **today only**, the target is scaled to the waking time that has passed, with a minimum of 60 points.

### Worked example (your routine)

| Time | State | Hours | Points |
|---|---|---|---|
| 10:00–11:00 | UNRECORDED | 1 | -21 |
| 11:00–12:00 | WASTED (freestyle, doomscrolling) | 1 | -21 |
| 12:00–15:00 | UNRECORDED | 3 | -63 |
| 15:00–18:00 | PLANNED_LEISURE (followed the plan) | 3 | +45 |
| 18:00–21:00 | PRODUCTIVE | 3 | +180 |
| 21:00–23:00 | UNPLANNED_LEISURE (series via freestyle) | 2 | -30 |
| **Total** | | **13** | **earned = 90** |

Score = round(90 / 480 × 100) = **19**

## 4. Mascot face

**Mascot score = round((today's daily score + month-to-date score) / 2)**. If only one exists, it is used. If neither exists, the face is NEUTRAL with no number.

Face bands are checked on the rounded number, so the face and the number always match:

| Score | Face |
|---|---|
| 85 to 100 | CELEBRATE |
| 70 to 84 | HAPPY |
| 55 to 69 | NEUTRAL |
| 35 to 54 | SAD |
| 0 to 34 | CRYING |

Overrides, checked in this order:
1. **23:00 to 07:00: SLEEPY.** Between 07:00 and 10:00, the face follows the score.
2. **Two or more overdue deadlines cap the face at SAD.**
3. **An exam 0 to 3 days away with a score below 60: PANIC.**

## 5. Monthly score (the month card)

- Average of the daily scores for each scored day in the month, from your first tracked day up to today (or the last day of a finished month).
- Every tracked day counts equally.
- The card face uses the same bands as the daily face, without the overrides.

## 6. Monthly Wrap

Each month card shows the year and month, the mascot face, and the percentage. Tapping a card opens the wrap:

- Score, face and days scored.
- Hours in each state.
- **Most time:** the state with the most hours (not counting unrecorded time).
- Best day and worst day.
- Days at 70 or above.
- Up to three focus suggestions, ranked by points lost:
  1. Blank time averages an hour or more a day: plan blocks ahead.
  2. Wasted time averages 30 minutes or more a day: names your heaviest waste hour.
  3. Productive time is under 8 hours a day: names your most productive hour.
  4. Unplanned leisure outweighs planned leisure: planning it turns each hour into a reward.
  5. Fewer than half of scored days reach 70: aim for one productive block daily.
  6. The score rose from last month: keep what worked.

All suggestions come from your own numbers. Nothing is sent to an AI or the internet.

## 7. Design checks

- Sleep is never scored.
- A minute is never counted twice.
- Future minutes are never scored.
- Logging a bad activity is never worse than leaving the time blank.
- Blank time can only lower the score.
- Days before your first tracked day are excluded from the month.
- The face and the number come from the same rounded value.

## 8. Category mapping (decisions to confirm)

- Calendar **Book** is treated as PRODUCTIVE, to match Reading.
- Calendar **Custom** is CARE (neutral), since it isn't clearly entertainment or work.
- Calendar **Diary** is CARE, so writing a diary never hurts the score.
- **Working day, Holiday** and **reminders** have no time block, so they are ignored.
- Bytewise sessions count as 30 minutes each, starting at the time in `localTime`. A session whose time can't be read is skipped.
