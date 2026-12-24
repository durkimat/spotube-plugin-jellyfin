#!/bin/sh
# Makes the small music library the server tests expect: plain tones, so nothing is anyone's recording.
# Usage: scripts/make-test-music.sh <empty folder>    (set FFMPEG if ffmpeg is not on the PATH)
set -eu
out=${1:?give a folder to write into}
ffmpeg=${FFMPEG:-ffmpeg}

# song <artist> <album> <year> <genre> <number> <title> <seconds> <hz> <flac|mp3>
song() {
    dir="$out/$1/$2"
    mkdir -p "$dir"
    case $9 in
        mp3) codec="-c:a libmp3lame -b:a 320k" ;;
        *) codec="-c:a flac -sample_fmt s16" ;;
    esac
    # shellcheck disable=SC2086
    "$ffmpeg" -nostdin -loglevel error -f lavfi -i "sine=frequency=$8:sample_rate=44100:duration=$7" -ac 2 $codec \
        -metadata artist="$1" -metadata album_artist="$1" -metadata album="$2" -metadata date="$3" \
        -metadata genre="$4" -metadata track="$5" -metadata title="$6" "$dir/0$5 $6.$9"
}

song "Tone Testers" "First Signals" 2020 Rock 1 "Sine of the Times" 60 220 flac
song "Tone Testers" "First Signals" 2020 Rock 2 "Middle A" 45 440 flac
song "Tone Testers" "First Signals" 2020 Rock 3 "Higher Ground Wave" 40 660 flac
song "Tone Testers" "Second Harmonic" 2022 Rock 1 "Overtone" 50 880 mp3
song "Tone Testers" "Second Harmonic" 2022 Rock 2 "Beat Frequency" 40 330 mp3
song "The Oscillators" "Square Deal" 2021 Jazz 1 "Duty Cycle" 45 250 mp3
song "The Oscillators" "Square Deal" 2021 Jazz 2 "Rise Time" 35 500 flac

printf '[00:00.00]First line of the song\n[00:10.00]Second line after ten seconds\n[00:20.00]Third line\n' \
    > "$out/Tone Testers/First Signals/01 Sine of the Times.lrc"
