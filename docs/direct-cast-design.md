# Direct casting: design

Status: implemented, in `core/cast`.

## Problem

On some phones Play Services stops finding Chromecasts: no device appears in etincelle, nor in
Android's own cast screen, until Wi-Fi is turned off and on again. Observed on the Edge 20 Pro
(Android 13) with the Chromecast `jardin`, 2026-11-14:

- jardin advertises `_googlecast._tcp` and `_9527437F._sub._googlecast._tcp` and answers every query
  the phone sends, within about 300 ms, with well-formed packets (captured on a wired host).
- Play Services keeps re-asking for jardin's SRV record with queries whose answers are multicast,
  and never lists the device. Its own unicast-answer (QU) queries do not help either.
- A query sent by the app from an ordinary ephemeral port gets jardin's full answer (PTR, SRV, TXT,
  A) back on that port in under 100 ms, every time ("legacy unicast", RFC 6762 section 6.7).
- Sending a QU query from port 5353 so that the unicast answer reaches Play Services' socket was
  tried and does not work.

So the app can find Chromecasts by itself, but the Cast SDK can only connect to devices Play
Services discovered; there is no API to hand it a device found elsewhere.

## Goal

When Play Services does not see a Chromecast that the app finds by itself, etincelle still lists it
and casts to it, with the same features as today: live, start-over, catch-up and recordings; play,
pause, rewind, forward, seek bar, back to live; the programme bar; volume keys; stop; return to the
phone; switching device; recovery on stream errors.

Non-goals for the first version:

- Android's system cast notification and lock-screen controls (provided by Play Services today).
- Resuming a direct session after the app has been killed.
- Replacing the Play Services path. It stays the default whenever it sees the device.

## Overview

Three new pieces in `core:cast`, and an integration step in `CastPlayerController`:

1. `CastScanner`: finds Chromecasts with legacy-unicast mDNS queries.
2. `CastChannel`: a client for the Cast v2 protocol (TLS on port 8009), with device authentication.
3. `DirectCastPlayer`: a media3 `Player` driving the receiver over that channel, so the existing
   player UI, the programme bar and `LivePlayback` work unchanged.

The receiver (`9527437F`, a standard CAF receiver) needs no change: it accepts LOAD, PLAY, PAUSE,
SEEK, STOP and status requests on the standard media namespace from any sender.

## 1. Discovery: `CastScanner`

- On the existing idle rediscovery tick (every 12 s, foreground only, not casting) send one query
  from a fresh IPv4 socket bound to port 0, to `224.0.0.251:5353`, for the PTR records of
  `_googlecast._tcp.local`. Read answers for 1.5 s, then close the socket.
- The socket is bound to the Wi-Fi network (`ConnectivityManager`, `Network.bindSocket`), so the
  query never goes out over mobile data.
- Parse PTR, SRV (port), TXT (`id`, `fn` name, `md` model, `ca` capabilities) and A (address).
  A device whose `ca` says it has no screen (its first bit is 0), a speaker or a group of them, is left
  out. Whether one can run the receiver is only known once it is asked to. The receiver's subtype
  (`_<appId>._sub._googlecast._tcp.local`) told that before, but Chromecasts leave it out of such an
  answer now (seen on jardin with firmware 3.74 and on a Google TV Streamer, 2026-12-25).
- A device not seen for three rounds (about 40 s) is dropped.
- No multicast lock and no new permission: the answers are unicast.
- The parser is a pure function, unit-tested with answers built as jardin's are.

Picker merge in `CastController`: a device is listed once. The Play Services route wins when it has
the same device (matched by the Cast device id, from the TXT `id` and from `CastDevice.deviceId` in
the route extras, equal on jardin and on a Google TV Streamer, with the name plus address as fallback).
Direct devices get a route id prefixed `direct:` so `connectTo` knows which path to take.

## 2. Protocol: `CastChannel`

Transport:

- TLS to `<address>:8009`. Chromecasts use a self-signed certificate, so the TLS layer cannot verify
  it. Identity is checked by device authentication instead (below), and nothing sensitive is sent
  before it succeeds.
- Messages are a 4-byte big-endian length followed by a `CastMessage` protobuf (protocol version,
  source id, destination id, namespace, payload type, UTF-8 or binary payload). The encoder and
  decoder are written by hand (varints and length-delimited fields), with no protobuf dependency.
- Payloads are JSON (`org.json`, already used), except device authentication, which is binary.
- One reader thread; writes are serialized on a thread of their own; events are posted to the main
  thread.

Namespaces:

| Namespace | Use |
|---|---|
| `urn:x-cast:com.google.cast.tp.connection` | CONNECT and CLOSE, to the platform (`receiver-0`) and to the app's transport id |
| `urn:x-cast:com.google.cast.tp.heartbeat` | PING every 5 s, answer PONG; 20 s without anything read end the session |
| `urn:x-cast:com.google.cast.receiver` | LAUNCH, GET_STATUS, STOP, SET_VOLUME (level and mute) |
| `urn:x-cast:com.google.cast.media` | LOAD, PLAY, PAUSE, SEEK, STOP, GET_STATUS; MEDIA_STATUS updates |
| `urn:x-cast:com.google.cast.tp.deviceauth` | device authentication challenge and response |

Device authentication:

- Right after the TLS handshake, send an `AuthChallenge` with a random nonce. The device answers
  with its certificate, intermediate certificates and a signature over the nonce and the TLS
  certificate it presented.
- Verify that the chain leads to Google's Cast root certificates (public, embedded in the app,
  taken from Open Screen) and that the signature matches the TLS
  certificate of this connection. On failure the connection is closed and the device is not used.
- The device must also hand a current revocation list (`crl` in its answer, a `CrlBundle` signed under
  the Cast CRL root, also embedded) that revokes no certificate of its chain, by key or by serial
  number. Open Screen checks the same list but ignores the result by default (`kCrlOptional`); here a
  missing, expired or badly signed list refuses the device, or a device key extracted and since
  revoked would still pass. Seen on a Chromecast with Google TV: a list valid eight days, with 26
  revoked keys and 33 serial ranges.
- This is what lets the app send the DRM token and, for continue-watching, the access token, without
  trusting whatever answers on the LAN.

Session steps:

1. Connect, authenticate, CONNECT to `receiver-0`, start heartbeats.
2. GET_STATUS. If `9527437F` is already running (another sender), join its transport id;
   otherwise LAUNCH it and wait for the RECEIVER_STATUS that carries the transport id.
3. CONNECT to the transport id, then send LOAD with the same media information and customData as
   today. `FuboCastMediaItemConverter`'s customData code is moved to a pure function used by both
   paths, so the receiver contract has one definition.
4. Follow MEDIA_STATUS (broadcast on changes) and send GET_STATUS every 5 s for the position.
5. Stop: receiver STOP with the session id, which ends the receiver app (as with Play Services).
   Return to the phone: read the position, STOP, CLOSE.

## 3. Player: `DirectCastPlayer`

A media3 `SimpleBasePlayer` (available in 1.7.1) backed by the channel:

- State from MEDIA_STATUS: `playerState` (IDLE, BUFFERING, PLAYING, PAUSED) to media3 states and
  `playWhenReady`; `idleReason` ERROR to a player error, which feeds the existing recovery path.
- Position: the last `currentTime`, advanced by the time elapsed since while `playerState` is
  PLAYING, so the bar moves smoothly (`playbackRate` is not used, see the notes below).
- Live: a single-window timeline marked live, built from the status' `liveSeekableRange`
  (start and end), so `LivePlayback.behindLiveEdgeMs`, `castRewindOffsetMs`, `liveBarGeometry` and
  `seekToFraction` work as they do with media3's `CastPlayer`. Whether the receiver's player time is
  epoch-based (which would give the timeline a wall-clock anchor and a better programme bar than
  today's cast path) is to be measured; parity with `CastPlayer` is the baseline.
- Commands: `setPlayWhenReady` to PLAY or PAUSE, `seekTo` to SEEK (`currentTime` = window start +
  position), `stop` to receiver STOP, `setMediaItem` and `prepare` to LOAD.
- Volume and mute through the receiver namespace, for the phone's volume keys.

## 4. Integration

As built (step 4), slightly simpler than first planned:

- The direct path has its own small branches in `CastPlayerController` instead of a `RemoteSession`
  interface over both paths, so the Play Services cast code is left exactly as it was.
- `DirectCastPlayer` is the current player during a direct cast, so the cast bar, the full-screen cast
  controls, the connect animation and the volume overlay behave as on the Play Services path.
- Volume keys: while a direct cast is up they drive the receiver volume (SET_VOLUME). A Chromecast
  reporting `fixed` volume still applies the level in software (checked on jardin).
- Switching device to or from a direct cast goes through the phone: playback comes back to it where
  the TV was ("Cet appareil"), then it is cast to the new device, which picks up from there. A Play
  Services cast ends asynchronously, so the direct connect waits for playback to be back on the phone.
- Recovery: the receiver handles its own errors (it reloads its cached request, reported as IDLE
  INTERRUPTED), so, as on the Play Services path, a stall of 30 s or a reported error makes the phone
  resolve a fresh stream and load it again, within the same retry budget.
- Another sender: every sender on a receiver hears its statuses, which name what it plays (`media`) or loads
  (`extendedStatus`, at first the only place when it comes over something else). Once the receiver has named a
  stream of this phone's, or refused one, and names one this phone never loaded there, or had replaced by then,
  that one is somebody else's: it is neither replaced by a recovery nor stopped with the session. The streams are
  told apart by their address without its query, the access token, so the same channel or film cast by another
  sender passes for this phone's own. The official receiver names what it plays in its own way: with it nothing is
  told apart. On the Play Services path the same is read from the Cast library's `MediaStatus.mediaInfo`, filled
  from either place.
- The place of the phone's own programme (position, or time of day behind the live point, and whether it was
  paused) is noted up to each status, and stands while the receiver says nothing of it: loading, stopped on
  an error, or playing another sender's. Returning to the phone and recoveries start from it. A receiver sends
  no status while paused, but its live point moves on: on both paths the time since the last one counts then, and
  the time a load has taken so far. A live programme loaded again after a failure is asked for at the time of day
  it was at, its distance to the live point worked out as it is sent.
- A dropped connection (an I/O error, not a stop on the TV) is rejoined: reconnect to the same device and join the
  receiver still running, after 1, 3, 6 and 10 s, then give up. A Wi-Fi network that comes up during one of these
  waits is tried at once, besides. An error or a stall there only counts once the
  receiver has named a stream of this phone's again, where they can be told apart: while one hangs it answers
  nothing, and that one may be another sender's. Returning to the foreground no longer clears the state of a direct
  cast. Back on the root screen only backgrounds the app (Android 12 and later), so the session survives it; a
  killed process does not (not a goal).
- What is asked while the connection is down is done once it is made again. A PLAY, PAUSE or SEEK stands until the
  receiver has answered it, by the number of its request, or for 30 s on a connection that stays up: the last play or
  pause and the last seek left without an answer are sent again on the next connection, when the receiver has named
  this phone's stream and says where it is. A load whose connection is lost is not a refusal: what was picked stays,
  and is loaded where it was asked for if the receiver, asked on the next connection, has not had it, unless it has
  another sender's stream that it did not name before. When the receiver cannot say so, the official one or one that
  had the same stream already, it is loaded if that load had no answer. A pause or a seek asked for on a programme so
  waiting is lost, as on one being loaded. What the phone was casting out and still plays is cast out again from
  where it is, unless the receiver plays it: no answer to the first load is left to say that it failed. Should the
  receiver stay out of reach, it is stopped later as below, as it may play along with the phone. After a load that
  got no answer five more are tried, each within a minute of the last. The phone says so when what was picked is not
  played in the end. The volume keys do nothing meanwhile: the level of the TV is not known. Over Play Services all
  this only holds once its session is lost and taken over: what is asked while it is suspended is lost if it resumes.
- A programme picked on a connection that is up, or just made again, and that the receiver refuses, or has another
  sender's instead of: what the receiver still had of this phone's goes on, and is what the app plays again, for the
  next episode, the resume point and "Cet appareil". Without any, or when that had ended or been stopped there, the
  player is closed, as nothing would play behind it, and the connection stays for the next pick. It is left open when
  another sender had replaced this phone's, where they can be told apart: "Cet appareil" then plays on the phone what
  was picked. Picked while another was on its way from the phone, and refused, it ends the cast: that one may come up
  on the TV all the same. One that the receiver takes over what it had, and fails on, is no refusal: what it replaced
  is gone, and it is recovered from as any error. Over Play Services a refusal is not noticed: the app stays on what
  was picked and, with the official receiver, times the next episode of that one by what plays.
- A cast ended before anything was sent (its fresh stream could not be had, "Cet appareil" or another device picked
  meanwhile) leaves what the receiver plays, on both paths and with either receiver: it is only stopped if this phone
  launched it, rather than joined it, and nothing has been loaded there since. Launched over a connection that was
  lost before that, it is left too, empty, for its own idle timeout to close. This is about a programme that was to be
  sent. Connected with none, as after the app was restarted under its own cast, what plays there is taken for this
  phone's: "Cet appareil" and signing out stop it. Another device picked leaves what plays there, as nobody asked for
  it to stop: this phone's own from before the restart too, which can then play on both. From one Play Services
  device to another the app only selects the route: what becomes of the first receiver is up to Play Services.
- Ending a cast ("Cet appareil", signing out, another device picked) while its connection is down cannot stop the
  receiver. Nor may a STOP it does not answer within 5 s, on a connection that died without showing it yet. If this
  phone has loaded something there, it is then stopped later over a connection of its own, tried every 3 s for two
  minutes, unless it names another sender's stream by then or this phone casts to it again. With the official
  receiver another sender's is told by its media session number, the one of the last status the app's own connection
  had, and it is left alone without one: a cast over Play Services ended before it was taken over, or a load whose
  connection went before the answer. What another sender loaded before that status is not told apart then, and is
  stopped, as may be what one loads on a receiver closed and started again since, which counts from 1 again. The
  same programme cast by another phone in those two minutes is not told apart, and is stopped. A suspended Play
  Services session ends the same way, but not when another Play Services device is picked. Over Play Services the app
  is not told whether its commands arrive: what is asked on a session whose connection is dead without it having
  noticed is lost, the end of the cast too.
- A command the receiver refuses (INVALID_REQUEST, INVALID_PLAYER_STATE) is shown as taken until then: a status is
  asked for, which puts back what the receiver does.

## 5. Security

- Nothing listens on the phone; all connections are outgoing, on the Wi-Fi network only.
- No token is sent before device authentication has succeeded.
- Input from the network (mDNS packets, Cast messages) is parsed with explicit bounds checks: length
  prefix capped (64 KiB), name compression pointers only backwards with a depth limit, record
  lengths checked against the packet.

## 6. Testing

Unit tests: mDNS parsing (answers built as jardin's are, truncated and looping packets), Cast message
framing (round trip, oversized and short frames), MEDIA_STATUS to player state and live timeline
mapping, customData built identically for both paths.

On the Edge 20 Pro with jardin, on the direct path (Play Services blind) and, after a Wi-Fi toggle,
on the Play Services path:

- discovery and picker; connect animation; live cast; start-over; catch-up; recording
- play, pause, rewind 10 s, forward 30 s, seek bar, back to live, programme bar and times
- volume keys and mute; stop; return to the phone at the right position; switching device
- app to the background and back; receiver stream error recovery; Wi-Fi drop during a cast

## 7. Plan

Each step is reviewed, tested on the device and committed on its own:

1. Discovery and picker: direct devices appear; connecting is not wired yet.
2. Channel, device authentication, launch and LOAD: casting starts on the TV.
3. `DirectCastPlayer`: controls, position and programme bar.
4. `RemoteSession` integration: volume, stop, return to the phone, transfer, recovery, background.
5. README update, and the on-device test pass above.

Estimated size: about 1,200 lines of Kotlin plus tests, mostly in `core:cast`.

## Risks and open points

- Device authentication follows Open Screen's sender (`cast/sender/channel/cast_auth_util.cc`): the
  device signs the nonce followed by its TLS certificate (RSA PKCS#1 v1.5, SHA-256 or SHA-1), its
  chain must lead to the Cast Root CA or the Eureka Root CA, and its TLS certificate may live at
  most 4 days. Checked on jardin (chain: device, Chromecast ICA 21 (ATV), Cast Root CA; TLS 1.3; a
  2-day TLS certificate).
- On a LAUNCH, newer firmware first sends LAUNCH_STATUS and a RECEIVER_STATUS without the app; the
  session waits for the status that lists it. The app's transport id equals its session id.
- The receiver's live time is not epoch-based: `liveSeekableRange` runs from about 0 to the 4 h window
  length and both ends move forward together; playing sits about 1.5 s behind its end. The window's
  wall-clock start is therefore estimated from the phone's clock (the edge being now), which places
  the programme bar to within the stream's few seconds of delay (checked on jardin).
- Receiver statuses only come on changes, and `playbackRate` can read 0 while PLAYING: the player
  takes the speed from `playerState`, extrapolates between statuses and asks for one every 5 s.
- The receiver applies `live_rewind_sec` on PLAYER_LOAD_COMPLETE, before playback starts, and the
  player then joins the live edge, losing it (seen on jardin with the deployed receiver). The direct
  player therefore seeks the TV behind the edge itself once it plays with a known window; the same
  receiver behaviour probably affects a rewound Play Services cast, not checked. The receiver now waits
  for playback too (8fc08be in etincelle_receiver).
- Replacing a playing stream ("Regarder depuis le début" while casting), the receiver reports PLAYING
  while parked at the start of the window and only then jumps to the live edge, which undid a seek sent
  at that first PLAYING (seen on jardin: the TV stayed at the edge). The seek, ours and the receiver's,
  waits until the playhead is more than 5 s past the start of the window.
- Play Services sometimes lists, for a moment, a Chromecast it cannot reach from that phone (seen on
  the Edge 20 Pro with jardin). The picker then shows its route and hides our scanned entry for the
  same device, so a tap goes through Play Services and fails. When that session fails to start
  (onSessionStartFailed) and our scan has the same device, the cast-out goes direct instead. Whether
  Play Services reports such a failure, rather than staying stuck connecting, is not verified yet.
- A Play Services session and a direct session on the same receiver at once (two senders): the last
  LOAD wins, as with two phones today.
