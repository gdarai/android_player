# Audio Knizka

A Kotlin MP3 audiobook player targeting Android SDK 34 (Android 10 or newer).
The main screen contains only four large, icon-only controls:

| Control | Action |
| --- | --- |
| Blue previous | Tap to pause and restart the chapter; before one second, go back one chapter. Hold for five seconds to rewind within the current file. |
| Blue next | Tap to go forward one chapter, preserving playing/paused state. Hold for five seconds to skip forward within the current file. |
| Green play/pause | Rewind up to two seconds within the active chapter and play, or pause without rewinding. |
| Red close | Save position and close the app. Hold for five seconds to select a playlist. |

Without a playlist, previous, next, and play open selection. Choose a folder in
Android's system picker. All MP3s directly in that folder become the playlist;
subfolders and other formats are excluded. A new playlist always starts paused
at its first chapter.

Filename number groups are compared numerically in sequence (for example,
`2-2.mp3`, `2-10.mp3`, `3-1.mp3`). The extension is ignored when extracting
numbers. Files without numbers follow numbered files; ties use filename order.
Leading zeros do not change numeric values.

Selection shows the chapter count as `XY Kapitol`. Playback and navigation show
`Kapitola XY` with the active 1-based chapter number. Pausing with Play/Pause
shows the position and duration of the active file as `5:30 / 12:00` (using
total minutes even for files longer than an hour). Messages appear over the
controls for five seconds. Chapters advance automatically while playing; the
last chapter stops and resets to its beginning. Previous/next never wrap around.

With a playlist selected, holding previous or next pauses at five seconds and
jumps backward or forward by ten seconds immediately, then another ten seconds
every half-second held. Once the total skip exceeds 90 seconds, each further
half-second adds 30 seconds instead (for example: 90, 100, 130 seconds).
The popup shows `Skok -10s` or `Skok +10s` with
increasing totals. At the start/end of the file, it says `Skok max` and does
not seek into another chapter (forward seeking leaves the final second to play).
Releasing starts playback from the new location
even if playback was previously paused. Without a playlist, only short taps
open selection; holding these buttons does not seek.

The playlist, active chapter, and playback position are saved; reopening stays
paused. The player screen stays awake while visible, even when playback is
paused. The system screen timeout still applies elsewhere. Playback pauses
when you leave the app or manually lock the phone. There is no background
service or broad storage permission.
Cancelled selection preserves the previous playlist. Unavailable folders/files
and playback failures are reported through the popup; hold close for five seconds to
select again.

The launcher icon depicts a speaker above an open book. Source-level unit tests
cover filename ordering and chapter navigation. Building requires JDK 17 and an
Android SDK 34 installation; use `bash gradlew :app:assembleDebug`, and
`bash gradlew :app:testDebugUnitTest` for local unit tests.
