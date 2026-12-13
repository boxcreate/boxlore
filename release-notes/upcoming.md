<!--
Listener notes for the next release: what listeners will read in What's new, the app's Coming next
and the release announcement. Every PR that changes something listeners notice edits this list.

- Read the whole list first. If a line already covers the feature, edit that line so it says the net
  change since the last release (black to yellow, not a second "green to yellow" line).
- One line per change, in plain listener words: what they notice, not how it was built. No class
  names, CI or internal terms. The product name is boxlore (lowercase).
- Highlights: at most 3 lines, most important first. They open What's new and form the release
  announcement, which must fit one notification with its title (the PR check measures it). To add
  one when there are 3, move the least important down into its group.
- New, Improved, Fixed: keep lines about the same screen or feature together (show pages, the
  player, Home, Listening history, notifications, sync and backups...). Add a line right after
  the last line about the same screen, or at the end of its group when there is none.
- End a line with the PRs it covers, like (#1234) or (#1234, #1240). Optional.
- Announcement title: optional; without it the announcement reads "boxlore vX.Y.Z is here".

Release preparation keeps these notes as release-notes/vX.Y.Z.md and empties this list.
-->

Announcement title:

## Highlights

- When nothing is left to play, the player can now close by itself. Turn it on in Settings › Playback › Close player at end of queue.
- boxlore now always notices when you go offline: Downloads tells you, and anything you change syncs as soon as you're back online.
- Messages from boxlore have a new look: a coloured header for each kind of message, a label and big buttons within reach.

## New

- boxlore can now ask you a quick poll as a message, and you answer with a single tap.

## Improved

- On phones and upright tablets, messages slide up from the bottom; on sideways tablets and half-open foldables they open as a panel in the middle. Steps in a tip show as a numbered list, and tapping outside a message no longer closes it by accident.
- Messages and notifications can now open the player, Echo, a search, more Settings pages, or Feedback with a topic already picked.
- When there's more than one message, they show one after another, never on top of another prompt. Some only appear for a limited time, Not now sets one aside for later, and a message you've closed won't notify you again.
- On Home, the Jump back in and New episodes cards in the Cover style keep each episode's colour as they load instead of flipping it; only the words and buttons fade in.
- On Android TV, Search now finds episodes as well as shows, and you can play one straight from the results.
- Settings › Privacy now ends with a link to the full privacy policy.

## Fixed

- A finished episode you close or swipe away no longer comes back to the miniplayer after your library syncs.
- With the player open over Settings or Echo, Back now closes the player first instead of the page underneath.
- On Home and show pages, notices such as Undo no longer hide behind the miniplayer while you're at the top of the page.
- On Home, the time-of-day rows now show in your app language instead of English, and so do the mood chips in Explore's For you.
- On show pages, an episode's picture now lines up with its title and description when both run to two lines.
- On The Daily's show page, pressing and holding the latest episode no longer cuts off its edges, and it's marked as selected like the other episodes.
- Buttons on messages now open the screen they point to, and a button for a screen your version of boxlore doesn't have no longer shows.
- A screen opened from a notification now goes Back to where you were, tapping Home or Library afterwards shows that tab again, and reopening boxlore from Recents no longer opens the screen twice.
- When Google Play can't install an update right now, App updates says so and offers to open Google Play, instead of saying the update needs a newer Android version.
- On a phone turned sideways, the floating navigation bar no longer leaves a blurred patch on the page beside it.
- On Android TV, Home's top card shows the whole cover, covers on Home and in the side menu no longer cut off show names, and the player's progress bar no longer shows a stray dot when an episode has just started.
