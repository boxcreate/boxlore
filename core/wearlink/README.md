# `:core:wearlink`

## Purpose

Owns the link between the phone app and boxlore on a Wear OS watch: the values the two exchange, how they are packed, the connection over the system's wearable service, and the phone's end of the conversation.

The watch is treated as one more device. Follows, unfollows and listening travel as the same sync rows the phone exchanges with the cloud (`:core:network`), so the phone merges them with the rules it already has.

It does not own the watch's end (that is [`:wear`](../../wear/README.md)), the phone's library or player (the app passes them in as ports), or any screen.

## Public API

- `WearLinkProtocol`: the paths and capability names. They are stored by the system on both devices and never change.
- Values (`WearLinkModels.kt`): `PhoneLibrary`, `WatchChanges`, `PhoneNowPlaying`, `WatchNowPlaying`, `WearLinkSettings`, `WearLinkCommand`, `EpisodeListRequest` / `EpisodeListReply`, `WearLinkShow`, `WearLinkEpisode`, `WatchStoredEpisode`. `PhoneLibrary` also carries the phone's New episodes and Daily Mix.
- `WearLinkCodec`: compressed JSON. Unknown fields are ignored; unreadable bytes decode to null and are reported through `onDecodeFailure`. `encodeLibrary` cuts a library that would not fit one item.
- `WearLinkTransport`: publish, read, follow changes, send and request. `GmsWearLinkTransport` is the real one; every failure answers "not available". `NoWearLinkTransport` and `RecordingWearLinkTransport` are for devices without the service and for tests.
- `PhoneWearLink`: the phone's end, one per app. `start()` does nothing until a watch has made contact once. `onItem`, `onCommand` and `onRequest` take what the app's listener service receives. `status` and `settings` feed the Wear OS settings page; `setShowsLayout` and `setStorageLimitMb` change the watch's settings. `playOnWatch` moves the phone's episode, place and queue to the watch; `playOnWatchOffer` is true after the phone took over from a playing watch, until `dismissPlayOnWatchOffer`.
- `PhoneWatchDownloads` (`PhoneWearLink.watchDownloads`): Send to watch. `send` and `remove` order one episode onto or off the watch; `WatchCopyRules.of` reads its state (`WatchCopy`) from what the watch reports it stores.
- `PhoneLibraryPort`, `PhonePlayerPort`, `PhoneAccountPort`: what the app implements over its repositories and the account. `PhoneLibraryPort` answers a show's saved episodes with when the phone last read its feed, and reads the feed first, within the phone's own freshness rules, when the watch asks for a fresh list. `PhoneAccountPort` answers the watch's request to be signed in (`WatchSignInReply`).
- `PhoneLinkEvents`: where the link reports what passed through it (`PhoneLinkEvent`) for the app's usage counts; the watch sends none of its own.
- `PhoneLinkStore` (`SharedPreferencesPhoneLinkStore`, `PhoneLinkStore.InMemory`): what the phone remembers about the link.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/core/wearlink/
  WearLinkModels.kt         # protocol names and exchanged values
  WearLinkCodec.kt          # packing and the one-item size rule
  WearLinkTransport.kt      # the connection port, the absent link, the recording link
  GmsWearLinkTransport.kt   # the system's wearable service
  PhoneLinkPorts.kt         # ports the app implements, link status, the phone's store
  PhoneWearLink.kt          # the phone's end and its rules
  PhoneWatchDownloads.kt    # Send to watch
```

## Dependencies

- `api`: [`:core:network`](../network/README.md) (the sync rows).
- Libraries: play-services-wearable, kotlinx-serialization-json, coroutines (with play-services), core-ktx.
- Used by `:app` and `:wear`.

## Threading

`PhoneWearLink` runs on the scope it is given and never blocks a caller. The ports decide their own threads.

## Stable names

- Paths under `/boxlore/phone`, `/boxlore/watch`, `/boxlore/command`, `/boxlore/watch-command`, `/boxlore/episodes`, `/boxlore/sign-in`, and the capabilities `boxlore_phone` and `boxlore_watch`.
- Preferences file `boxlore_wear_link` and its keys (`SharedPreferencesPhoneLinkStore`).

## Tests

| Suite | Covers |
| :--- | :--- |
| `WearLinkCodecTest` | Every value survives packing, unreadable bytes, newer fields, the size rule, the phone's moving position |
| `PhoneWearLinkTest` | Idle until a watch appears, merging and confirming watch changes, a watch that starts over, player reports with the queue, commands, taking over from a playing watch, handing playback to the watch, episode requests, settings |
| `PhoneWatchDownloadsTest` | Sending and removing an episode, a watch out of reach, the state read from the watch's stored list |
