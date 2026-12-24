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
- Five new players: Shape board, Stack, Headline, Stage and Wheel. Try them in Settings › Appearance › Player.
- The boxlore brief has a new look on Home and on its own page. Tap any story on Home to play from there, or open the page to read it.
- Listening history has a whole new look. See when you listen, your total time and streak, what you play most and what you left unfinished.

## New
- Three new looks for the big cards at the top of Home: Headline, Big Play and Shapes. Try them in Settings › Appearance › Home.
- You can now archive an episode from its own page. Tap the Archive button beside Played, and tap Undo if you change your mind.

## Improved
- Library has a whole new look. Your shows lead the page, and tapping a cover opens that show. Liked episodes, Downloads, Listening history and Playlists each show what's inside, and the sections slide over each other as you scroll.
- Choose which shows come first in Library in Settings › Library: the ones you listen to most, the ones with the newest episodes, or the ones you pin.
- Your monthly story in Listening history is all new. See what each show was to you, how you listen compared with most people and your biggest day. Your earlier months have one too.
- The strip near the top of Home has a smaller close button, and when there are two, they share one row you can swipe.
- The other looks for the big Home cards are brighter and easier to read. Play now shows how far you've got and how much is left, and long titles fit better.
- Starting the Brief is smoother: Listen turns into Pause right away, with previous and next story buttons beside it.
- The Brief stays on Home after you finish it, so you can play it again.
- On an episode's page, the played button now just says Played and fills in once you've finished the episode.
- Moving around boxlore is smoother. Pages always open from the right and go back the way they came, and they follow your finger when you swipe back.
- Lore has a whole new look: one big question at a time, in its own shape and colours. Swipe up for the next, swipe down to go back, and tap it to flip it over for a hint. The navigation bar and Lore history wear the same colours.

## Fixed
- Moving the Brief page's progress bar no longer skips around in another episode that's playing.
- If you move to another spot while an episode is still loading, it now starts from there instead of jumping back.
- Episodes you add to the queue now play before the ones boxlore picks for you, so they no longer land in the middle of a story.
- The mini player no longer covers the buttons on the welcome screen.
- After you stop casting, Play works right away again. It used to do nothing until you started another episode.
- When boxlore can't get the latest Home rows, it tries again within minutes instead of waiting a day.
- In Library, the number on the New Episodes tab no longer counts episodes you've played or archived.
- On Darknet Diaries' show page, the picture at the top no longer has a black patch beside the flag.
- In Explore, search results no longer move down while you're reading them when more shows are found.
- When you open a link to a moment in an episode, it now starts there and keeps playing. Before, it could start somewhere else, keep jumping back, or move the episode you were already playing.
- Swiping back from a show to the page you opened it from, like The best of boxlore, no longer flashes a blank screen.
- Opening boxlore is smoother. The app no longer flashes on the screen while the boxlore logo is still showing.
