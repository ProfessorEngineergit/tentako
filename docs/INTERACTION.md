# Interaction rules

Tentako should feel like an Android app first. Anyone who has used Gmail, Files or
Photos should guess right on the first try. These rules apply to every screen.

## Tap, long press, drag

| Gesture | Means | Hold | Haptic |
| --- | --- | --- | --- |
| Tap | Open or do the obvious thing | – | none |
| Long press on a list row | Select it and enter selection mode | system long-press timeout (about 400 ms) | `LongPress` |
| Tap while selecting | Add or remove the row | – | `SegmentTick` |
| Long press on a code, log or diff line | Select or copy that line | system timeout | `LongPress` |
| Long press on the tab bar (or rail, top tabs) | Open "Arrange tabs" | 1.5 × system timeout (about 600 ms) | `LongPress` |
| Long press on the tab bar in the simple view | Open the menu that switches the view, its tabs are fixed | 1.5 × system timeout (about 600 ms) | `LongPress` |
| Long press on a feed entry | Offer less of its repository or person | system timeout | `LongPress` |
| One finger on a picture that gets marked | Draw the box, the line or the black | – | none |
| Two fingers on it | Zoom and move it, never draw | – | none |
| Drag a tab while arranging | Pick it up right away; no extra hold needed | – | `LongPress` when picked up |
| Tap a tab in the tray while arranging | Add it at the end of the bar | – | `SegmentTick` |
| Drag a picked-up item | Move it; others make room | – | `SegmentFrequentTick` at each new slot |
| Drag out of the bar or onto the tray | Remove it | – | `GestureThresholdActivate` when it would be removed |
| Swipe a row sideways | The swipe actions from the settings | – | `GestureThresholdActivate` when far enough |
| Pull down | Refresh | – | none |

Arranging takes a longer hold than selecting. That way a long press meant to
select never starts a drag by accident. The longer hold is only for places that
are not lists (tabs, home sections). Lists always select.

## Selection mode

- The top bar becomes a selection bar: close (×), how many, then the actions.
- Back leaves selection mode before it leaves the screen.
- Swipes are off while selecting, so a sideways drag can't act on one row by mistake.
- "Select all" picks what is loaded, not every page.
- Bulk actions use the same undo window as single ones and show one snackbar for all.
- Leaving the screen or changing the filter ends selection.

## Where long press does something

- Inbox: select notifications → done, read, snooze, mute.
- Issue and pull request lists of a repository, triage queue: select → label, assign, close.
- My work and the Pulls tab (across repositories): select → copy or share the links.
- Repository lists: a menu to pin, star, save to a list or share.
- Code view, logs, diffs: select or copy lines.
- Tab bar, rail and top tabs: arrange. Up to six tabs fit in the bar; TalkBack gets "move left", "move right" and "remove" actions on each tab.
- Images in markdown: a menu with open on the web, copy link and share. A tap still opens a
  link around the image. Text links only open on tap for now; the Markdown renderer gives no
  hook for a long press on them.

## Haptics

Subtle by default. Only actions people repeat a lot or need to feel (thresholds,
selection, picking something up) get haptics. The onboarding and other one-off
places may be playful. The motion setting "reduced" also turns off decorative
haptics. Haptics that confirm an action stay.
