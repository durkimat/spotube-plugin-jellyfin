# Jellyfin plugin for Spotube

Browse, play and download the music on your own [Jellyfin](https://jellyfin.org) server from
[Spotube](https://github.com/KRTirtho/spotube).

This is an unofficial plugin, not made or endorsed by the Jellyfin or Spotube projects.

## What it does

| Use it as | What you get |
|---|---|
| Metadata | Home page, genres, search, albums, artists, playlists, favourites, radio from a song |
| Audio | Plays and downloads your files, as they are or as smaller MP3 copies the server makes |
| Lyrics | The lyrics your server holds, synced if it has timings |
| Scrobble | Adds to the play count on your server |

As the audio source it can also play songs picked from another metadata source, when your server
has a file with the same title and artist. It would rather play nothing than the wrong song.

## Install

1. Get `jellyfin.smplug` (from the releases page, or build it yourself as below).
2. In Spotube open **Settings, Plugins**, choose **Install**, then **Install from file**.
3. Select **Jellyfin** for each job you want it to do.
4. Press **Login** and give your server's address, user name and password.

Needs a Spotube release that accepts plugin interface 0.2.x (tried with 6.2.0 on Android).

## Your password and your server

- The password is sent to your server once to sign in, and is not kept. The server returns an
  access token, which the plugin stores on your device until you log out.
- An `http://` address is not encrypted. Use it only on your own network.
- Stream addresses include the access token, and Spotube 6.2.0 writes request headers to the
  Android system log. Treat logs you share as secret, or log out afterwards to cancel the token.
- The plugin talks to your server and nothing else.

## Limits

- Only tried against Jellyfin 12.4, and only on Android.
- Pictures show only where your server has artwork.
- Smaller copies are made while they are sent, so their size is not known in advance.

## Build and test

Needs JDK 17 or newer.

```sh
./gradlew packagePlugin     # build/distributions/jellyfin.smplug
./gradlew jvmTest           # tests that need no server
```

The server tests change favourites, playlists and play counts, so **run them only against a
throwaway server**, never your own library. Make the test music, add it to a new Jellyfin as a
music library with a user called `tester`, then:

```sh
scripts/make-test-music.sh /path/to/empty/folder
JELLYFIN_URL=127.0.0.1:8096 JELLYFIN_USER=tester JELLYFIN_PASSWORD=... ./gradlew jvmTest
```

## Licence

AGPL-3.0-or-later, the same family as Spotube. See [LICENSE](LICENSE).
