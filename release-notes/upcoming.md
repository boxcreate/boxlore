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

## New

- The player can now close by itself when nothing is left to play, so you no longer have to swipe the miniplayer away. Turn it on in Settings › Playback › Close player at end of queue.
- boxlore can now send you a quick poll as a message, and you answer it with a single tap.

## Improved

- On Android TV, Search now finds episodes as well as shows, and you can play one straight from the results.
- On Home, swiping to the Jump back in and New episodes cards in the Cover style no longer flips their colours as they arrive: each episode's colour is there from the start, and only its words and buttons fade in.
- Messages from boxlore now have a coloured header with its own look for each kind of message, a label and big buttons within reach. On phones and tablets held upright they slide up from the bottom; on tablets turned sideways and half-open foldables they open as a panel in the middle. Steps in a tip now show as a numbered list. Tapping outside a message no longer closes it by accident; use its close button or its own button instead.
- Messages and notifications can now also open the player, Echo, a search, more Settings pages, or Feedback with a topic already picked.
- When boxlore has more than one message for you, they now show one after another, never on top of another prompt or the screen a message just opened, and some only appear for a limited time. A message you've already closed no longer notifies you again, and Not now sets a message aside, so one meant to show again can come back later.
- Settings › Privacy now ends with a link to the full privacy policy.

## Fixed

- On Android TV, Home's top card shows the whole cover, covers on Home and in the side menu no longer cut off show names, and the player's progress bar no longer shows a stray dot when an episode has just started.
- On show pages, an episode's picture sits level with its title and description when both run to two lines.
- On The Daily's show page, pressing and holding the latest episode no longer cuts off its edges, and it's marked as selected the same way as the other episodes.
- On Home and show pages, short notices such as Undo no longer hide behind the miniplayer while you're at the top of the page.
- A finished episode you close or swipe away no longer comes back to the miniplayer after your library syncs.
- On Home, the time-of-day rows now show their names in your app language instead of English, and so do the mood chips in Explore's For you.
- With the player open over Settings or Echo, Back now closes the player first instead of the page underneath.
- Buttons on messages from boxlore now open the screen they point to, and a button pointing to a screen your version of boxlore doesn't have no longer shows.
- A screen opened from a notification now goes Back to where you were, tapping Home or Library afterwards shows that tab again, and reopening boxlore from Recents no longer opens the screen a second time.
- When Google Play can't install a boxlore update right now, App updates now says so and offers to open Google Play, instead of saying the update needs a newer Android version.
- When your connection drops, for example in airplane mode, boxlore now always notices: Downloads shows that you're offline, and what you changed while offline syncs as soon as you're back online.
- On a phone turned sideways, the floating navigation bar no longer leaves a blurred patch on the page beside it.
