![BeatPrompter Logo](../app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp)

# BeatPrompter Documentation

**BeatPrompter** is a time-sensitive visual prompter app for song lyrics and/or chords which places
a greater emphasis on visibility, timing and rhythm than other similar apps. By defining such things
as beats-per-minute, beats-per-bar, bars-per-line, etc, you can have a greater control over the
display, and by knowing that the on-screen text will definitely be in the right place at the right
time, BeatPrompter can display each line of the song in as large a font as possible, making it more
readable from a greater distance, or for users with imperfect vision.

BeatPrompter can also be used as a MIDI controller. It can respond to and send out MIDI signals at
key moments during a song. See the [separate MIDI documentation](./MIDI.md) for full details.

BeatPrompter reads song files that have been created in the popular ChordPro format, with several
custom additions.

**_BeatPrompter is FREE software. If you like it, please consider making a donation via:_**

<a href="https://www.paypal.com/donate/?hosted_button_id=4YW4C6YH3YE9J" target="_blank"><img src="../media/paypal.png" alt="Donate via PayPal" style="height: 60px !important;width: 217px !important;" ></a>
<a href="https://www.buymeacoffee.com/peeveen" target="_blank"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" style="height: 60px !important;width: 217px !important;" ></a>
<a href='https://ko-fi.com/G2G817J2JM' target='_blank'><img height='60' style='border:0px;height:60px;' src='https://storage.ko-fi.com/cdn/kofi6.png?v=6' border='0' alt='Buy Me a Coffee at ko-fi.com' /></a>

## Usage

Before using the BeatPrompter app, you will probably need to do a few things.

1. You cannot use BeatPrompter without some song files to play, so before going any further, you
	 should get some, or create some. They can be created with any text editor. If you want some demo
	 files to play with, try [here](../demo_files). You could also use the Ultimate Guitar lookup
	 filter, but as you probably know, the chords/lyrics on UG are of __varying__ quality.

2. If you are coming to BeatPrompter with an existing library of ChordPro song files, then you will
	 probably want to update those files with some BeatPrompter-specific tags. To see the full list of
	 tags that BeatPrompter can use, see [Supported Song File Tags](#supported-song-file-tags).

3. Make your song files available to the app. BeatPrompter currently reads files from the popular
	 (and free) [Google Drive](https://www.google.com/drive/), [Dropbox](https://www.dropbox.com/),
	 [Microsoft OneDrive](https://onedrive.live.com/about/en-gb/) and [GitHub](https://github.com/)
	 cloud storage services, so your files can be stored in one of these (Google Drive is recommended
	 for the excellent editing facilities). You can also store your song files directly in your device
	 storage. For instructions about synchronizing the content, see [Files](#files).

## Song List

When you first load the app, the song list will contain only the demo song. You will need to tell
BeatPrompter where your song files are stored (see [Files](#files) for details about synchronizing
BeatPrompter with your cloud storage).

Once you have some songs, the list will look something like this (shown here in light mode, though
the app also has a dark mode) ...

![Song List](../media/songList.png)

1. Bluetooth connectivity indicator. This icon will not be shown if you are not using Bluetooth
	 functionality. Also, it will look different depending on whether you are the band leader or not,
	 and whether or not you are connected.
2. This is the song and set list filter. If your songs contain any `{tag}` fields that specify
	 grouping tags (see the `{tag}` documentation
	 in [Supported Song File Tags](#supported-song-file-tags)), then this will be populated with those
	 values, allowing you to filter the list accordingly. Or if your songs exist in subfolders, the
	 folder names will be listed here. Also, any setlists you have created will be listed here (see
	 Setlists).
3. This button allows you to perform a simple text search of the current list of songs.
4. This is the main app menu. From here you can adjust preferences, synchronize your files, or sort
	 the song list according to various criteria.
5. This is the main list of songs.
6. A drum icon next to a song means that it can be played in “beat mode”, i.e. the song file has
	 timing information encoded into it, such as beats-per-minute, etc.
7. A document icon next to a song means that it can be played in “smooth mode”, where the song just
	 scrolls automatically at a fixed speed.
8. It is possible for a song to use no scrolling modes (if it does not contain a `{bpm}` or `{time}`
	 tag). Such songs can be displayed by BeatPrompter, but will not scroll automatically (“manual
	 mode”).
9. A music-note icon indicates that a song is associated with an audio file, which will be used as a
	 backing track when playing the song.
10. If a song supports multiple scrolling modes, it will use beat-scrolling by default, but you can
		choose what mode to use with a long-press on the song to display the advanced options menu.

## Playing A Song

To play a song, simply tap on the song in the list. A long press on the song will display the
advanced song options menu, and choosing “Play ...” will allow you to choose the variation,
transpose amount, scrolling mode, smooth-mode duration, no-audio, “Sync BPM to audio”
(see [Auto-Sync](#auto-sync)), and “Send MIDI clock?” options (see [MIDI](./MIDI.md)).

- The **Send MIDI clock?** checkbox appears in beat and manual modes (hidden in smooth mode) and
	defaults to the song/variation’s `{send_midi_clock}` directive or the global “Send MIDI clock
	signals” preference, allowing you to override it on an ad-hoc basis.
- In manual mode, when **Send MIDI clock?** is checked, MIDI clock signals begin as soon as the
	song is displayed. If the song does not define a `{bpm}` (for example, an Ultimate Guitar song),
	a **MIDI Clock BPM** slider (50–240 BPM) and **Tap** tempo button are shown so you can set the
	clock speed before playing.

![Song Options](../media/songOptions.png) ![Play Options](../media/playOptions.png)

Once you select a song to play, you will first see this screen which shows you the song title,
artist, the content of any `{comment}/{c}` tags from the song file, and any errors (with line
numbers) that BeatPrompter has encountered while interpreting the song file.

![Song Intro Screen](../media/songIntroScreen.png)

In this case, the song file has two errors.

- The `{count}` tag has been specified twice on line 3, which makes no sense.
- Also, on line 12, the `scrollbeat` offset has been moved to beyond the end of the following line
	or before the start of the current line, neither of which are permitted.

However, all being well, you are asked to tap the screen twice to start the song. The first tap will
take you to the actual song display screen, and the second tap will start it moving.

> ⚠️ It should be noted that, at this point, the screen orientation is locked. If you want to change
> orientation, you will have to go back to the song list screen first.

## Song Display Screen

![Song Display](../media/songDisplay.png)

- All colors (background, background pulse color, lyrics, chords, beat indicator, current-line
	highlight, etc) can be customized in the preferences menu.
- The lyric at the top of the display is what you should currently be playing/singing.
- In beat scrolling mode, the bar along the top of the display shows what beat the song is currently
	on, and the small white marker shows on which beat the display will scroll to the next line.
	Additionally, the entire background will gently pulse in time to the beat, though this can be
	disabled.
- Tapping the screen will pause/resume the song, and you can also scroll around the song using
	normal scrolling techniques. The song will automatically pause once you start scrolling. If you
	have a backing track, the track will stop while you are scrolling, and resume playing at the
	correct point when the song is started again. You can prevent accidental pausing/scrolling during
	performance by using one of the preference settings.

> This feature requires precise audio positioning, which is highly dependent on the audio format,
> the audio player, and your device capabilities. For best results, use the ExoPlayer audio player (
> configurable via Settings), and uncompressed formats such as WAV, though the accuracy is
> ultimately
> at the mercy of the audio firmware and your device’s specific implementation of the Android
> operating system.

- For each line in the song, BeatPrompter will try to fit it on the screen horizontally, using as
	large a font as possible. Note that you can control the minimum and maximum font size that
	BeatPrompter will use in the preferences menu.
	See [Settings - Song Display](#settings---song-display) for details.
- If a line is very long, or if the minimum font size means that the line cannot fit the screen,
	BeatPrompter will break it over multiple lines.
- ⚠️ Note that BeatPrompter will not display blank lines. If your song file contains lines with no
	lyrics or chords, they will not be displayed, though any tags contained on that line will still be
	processed. The only exception is if you have a “blank” line that starts with commas (bar
	markers) ... in this case BeatPrompter will insert a ▼ blank-line marker into the song display.

## Song Files

A song file is a plain text file that contains additional encoded information about the song. Here
is a short example of a song file:

```custom
{title:Happy Birthday}

Happy [D]Birthday to [A]you
Happy birthday to [D]you
Happy [D7]birthday, dear [G]Steven
Happy [D]birthday [A]to [D]you
```

The `{title}` tag contains the name of the song, and the rest of the file is the song lyrics with
the chords that should be played at the appropriate point in the lyrics. For a simple song like
this, there’s not much more that you need, but what if you a performing a longer song, perhaps with
a backing track, where it is important to keep time with the rhythm, and where you want to guarantee
that the words on the screen will never be too far ahead or scrolling too slowly? Well, that’s where
BeatPrompter comes in.

BeatPrompter allows you to define the speed of a song, either in beats-per-minute for songs with a
distinct rhythm, or in minutes and seconds for more fluid songs. You describe this information to
the app by inserting tags into your song files, much like how the title and chords were inserted
into the simple example above.

> ⚠️ Each line in a song file is limited to **256 characters** (measured after `[[...]]`
> placeholder substitution and before tags and chords are parsed). Any line exceeding 256 characters
> will be truncated and reported as a parsing error.

## Supported Song File Tags

Below are the tags and symbols that BeatPrompter interprets from a song file.

In cases where a tag has various synonymous names, all are listed. Note that all underscored tags
can
be used with or without underscores (for example, `{audio_latency}` or `{audiolatency}`,
`{with_midi_device}` or `{withmididevice}`), so only the underscored forms are shown in the table
below.

| Tag                                                                                                                                                                                                                                                                    | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `{title:abcd}` `{t:abcd}`                                                                                                                                                                                                                                              | Defines the title of the song. Unlike other apps that use the ChordPro format, this tag is **mandatory** in a BeatPrompter song file. If a song has no title, it will not be listed.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| `{subtitle:abcd}` `{st:abcd}` `{artist:abcd}` `{a:abcd}`                                                                                                                                                                                                               | Defines the subtitle for the song. In most cases, this is used to describe the original recording artist.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| `{count:n}` `{count_in:n}`                                                                                                                                                                                                                                             | _This setting is ignored when not using beat mode._ Defines how many bars of count-in there should be before the song (and any backing track) starts.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| `{tag:blah}`                                                                                                                                                                                                                                                           | Defines a grouping tag for the song (or for specific variations when placed inside conditional sections such as `{varstart}`…`{varend}`). You can define as many of these in a song file as you like. On the main song list screen, you can filter the list to include or exclude these grouping tags, so you can ask the app to show only songs marked as “Folk” or “80s”, or hide variations marked as “Looper”, etc.<br/><br/>Additionally, if any image files exist with a name of `for-tag-TAGNAME.*` (case-insensitive, where `TAGNAME` matches the `{tag}` value), they will be implicitly used as the icon for the tagged song/variation. If multiple tags match multiple image files, only the first match will be shown.                                                                                                                                                                                                                                                                                                                                                                        |
| `{bpm:n}` `{beats_per_minute:n}` `{metronome:n}`                                                                                                                                                                                                                       | Defines the beats-per-minute speed of the song. This can be a non-integer number if necessary, e.g. `{bpm:74.561}`. This can be redefined as often as once-per-line if a song changes speed throughout.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| `{beats_per_bar:n}` `{bpb:n}`                                                                                                                                                                                                                                          | Defines the number of beats to each bar. This can be redefined as often as once-per-line if a song changes timing throughout. _When BPB changes, the {scroll_beat} is automatically changed. If the difference between the scroll beat value and the previous BPB can be applied to the new BPB, then the scroll beat will be set with the same difference. Otherwise, it will be set to the last beat of the bar._                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| `{bars_per_line:n}` `{bpl:n}`                                                                                                                                                                                                                                          | Defines how many bars each line of the song covers. This can be redefined as often as once-per-line if a song changes timing throughout. _Because it is fairly common for a song to have a varying number of bars to each line, a shorthand way of defining the number of bars for individual lines has been implemented. See `{bars}` immediately below._                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| `{bars:n}` `{b:n}` `,`                                                                                                                                                                                                                                                 | This tag can be inserted anywhere in a song line to define how many bars that particular line lasts for. Alternatively, there is another method of defining this which is easier on the eye: the number of commas that a line begins with can also define how many bars that line covers, e.g.<br/><br/> `,,,This line [C]lasts for three [Bm]bars`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| `{scroll_beat:n}` `{sb:n}` `<` `>`                                                                                                                                                                                                                                     | _Beat-scrolling mode only._ By default, the song display will scroll to the next line on the last beat of the last bar of that line. So if a song has four beats to the bar, it will scroll on (and not after) the fourth beat.<br/>This is not always suitable, as sometimes the vocals for the next line begin before the last beat has completed. To change the beat on which the line scrolls, use this tag. Note that this change applies from that line onwards.<br/>Because it is fairly common for the scroll beat to vary from line to line, a shorthand way of adjusting the scroll beat is available. If a line ends with a number of > or < characters, then the scroll beat (for that line only) will be increased or decreased by one beat accordingly, e.g:<br/><br/>`{scroll_beat:4}[G]This line will scroll on [A#]the 4th beat`<br/>`But [D]this line will scroll on the second!<<`<br/><br/>Remember that reducing the scroll beat effectively increases the length of the next line by a number of beats, and vice versa.                                                             |
| `{pause:n}`                                                                                                                                                                                                                                                            | This causes the scrolling display to pause for a specified amount of time. The number should be in seconds, but does not have to be an integer, e.g. `{pause:12.5}` is allowed. This pause overrides any beat timing for the line on which the pause occurs, so once the pause ends, the display will scroll to the next line. While the pause is occurring, an on-screen indicator shows how long is remaining.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| `{soh}` `{eoh}` `{soh:#XXXXXX}`                                                                                                                                                                                                                                        | These tags mean start-of-highlight and end-of-highlight. Any text between these tags will be highlighted with the default highlighting color. You can also specify the color to use with the `{soh:#XXXXXX}` tag, where `XXXXXX` is a [hexadecimal color code](https://en.wikipedia.org/wiki/Web_colors).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| `#`                                                                                                                                                                                                                                                                    | Lines that start with the `#` character are assumed to be comments from the author of the song file, and are not processed.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| `{key:abcd}`                                                                                                                                                                                                                                                           | Declares the key of the song, which can be shown (and sorted) in the song list, and on the title screen.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| `{audio:abcd}` `{track:abcd}` `{music_path:abcd}`                                                                                                                                                                                                                      | Defines the audio file that should start playing. Despite the name of the legacy `music_path` tag, the value should be a name only, not a full path. You can define multiple `{audio}` tags on the same line. These will be associated with variations. You can also use `{audio:none}` for no audio. See the [Song Variations](#song-variations) section for more detail.<br/><br/>You can also define the volume to play the track at, e.g.:<br/><br/>`{audio:TakeMeAnywhere.mp3:88}`<br/><br/>The volume should be a percentage value between 0 and 100, specifying what percentage of the Default Track Volume setting the track will play at. If not specified, the default is 100%. You can override the Default Track Volume by preceding the volume value with “=”, e.g.:<br/><br/>`{audio:TakeMeAnywhere.mp3:=88}`<br/><br/>Audio filenames can end with `?` to mark them as optional (e.g. `{audio:TakeMeAnywhere.mp3?}`). If an optional audio file does not exist, no error is generated and it is treated as `{audio:none}`.                                                                 |
| `{audio_latency:n}`                                                                                                                                                                                                                                                    | Overrides the audio latency setting (in milliseconds) for this song. The value must be an integer between 0 and 10000.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| `{auto_sync}` `{autosync}`                                                                                                                                                                                                                                             | Enables audio-guided [Auto-Sync](#auto-sync) by default when playing this song variation (and pre-checks “Sync BPM to audio” in the Play Options dialog). May be placed inside conditional sections (such as `{varstart}`…`{varend}`) to enable Auto-Sync only for specific variations.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| `{time:n}`                                                                                                                                                                                                                                                             | _This setting is only used in smooth mode._ This defines how long it should take the display to scroll from the first line of the song to the last line. You can define this in minutes and seconds:<br/><br/>`{time:4:26}`<br/><br/>... or just in seconds:<br/><br/>`{time:312.56}`<br/><br/>BeatPrompter will take this time, subtract any `{pause}` time from it, and divide it by the number of bars in the song. The result is how long each bar will take to pass, so a line that spans one bar will take that amount of time to scroll offscreen, a line that spans two bars will take twice that time, etc.<br/><br/>You can also tell BeatPrompter to use the length of the backing track as the time value with the special `track` token, like this:<br/><br/>`{time:track}`<br/><br/>If you use this token, and then play the song with no backing track (using the advanced options menu), the time will be the length of the first backing track defined in the song file.                                                                                                                 |
| `{image:filename}`                                                                                                                                                                                                                                                     | Shows an image at this point in the song. Most common image formats are accepted. This allows you to simply scan in pages and use the BeatPrompter scrolling facilities to display them. Alternatively, you could insert small sections of handwritten tabs, etc, into normal text displays. Only one image tag is allowed per line; if an image tag is present on a line, all other visible content (words, chords) on that line is ignored. Image filenames can end with `?` to mark them as optional (e.g. `{image:chart.png?}`). If an optional image file does not exist, no error is generated.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| `{comment:abcd}` `{c:abcd}` `{comment@User:abcd}` `{c@User:abcd}` `{comment@User:abcd###XXXXXX}` `{c@User:abcd###XXXXXX}`                                                                                                                                              | Defines a comment. Note that comments defined _before_ the first line of the song will be displayed on the title screen, while comments defined _after_ the first line will be displayed as popup messages at the foot of the screen while the song is running. You can specify the audience for a comment using the @ symbol. This functionality operates in conjunction with the “User Name” preference. This prevents a user seeing a comment that isn’t intended for them. For example, only a guitarist would need to know the capo setting for a song, so you could put `{c@Guitarist:Capo 3}`, and only the user who has specified “Guitarist” as their user name would see it. You can also specify multiple names/roles within one comment, e.g. `{c@Bass@BackingVocals:blah}`. You can specify a color (using an extra “###” delimiter as shown). Be aware that comments shown on the song intro screen are always drawn against a black background.                                                                                                                                            |
| `{beat_start}` `{beat_stop}`                                                                                                                                                                                                                                           | If a song contains a mixture of sections that are played to a rhythm, and some that are not, then you can tell BeatPrompter where the beat sections start and stop using these tags. The non-beat sections will not scroll automatically: you will need to use some kind of manual scrolling mechanism until the next beat section is reached (e.g. Bluetooth pedal)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| `{filter_only}`                                                                                                                                                                                                                                                        | This tag will prevent the song from appearing in the “All Songs” list. It will only appear in set lists, tag lists, or subfolder lists. This is generally best used for “special occasion” songs that you don’t want to see in your list all the time (e.g. Christmas songs, etc). As well as using this tag in specific song files, you can create a file (any size) called `.filter_only` in a folder, and all songs in that folder will be treated as if they have the `{filter_only}` tag. This only applies to subfolders, not your “root” folder.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| `{soc}` `{eoc}`                                                                                                                                                                                                                                                        | Defines the start and end of a chorus section, which will be highlighted with the chorus color preference. Note that, unlike `{soh}` and `{eoh}`, these operate on a line-by-line basis: you cannot denote a line as being partially in the chorus.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| `{rating:n}` `{r:n}`                                                                                                                                                                                                                                                   | Give the song a rating of your choice, from 1 to 5. You can sort the list by this rating, in descending order of preference, to keep your favourites at the top.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| `{year:nnnn}` `{y:nnnn}`                                                                                                                                                                                                                                               | The year of release of a song. It can be shown in the song list, and used as sort criteria.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| `{icon:blah.png}` `{i:foo.jpg}`                                                                                                                                                                                                                                        | An icon that is associated with the song.It can be shown in the song list, and used as sort criteria. The value should be the name of an image file that is found in your cache of files (most image formats are supported). The image will be scaled down to fit the icon size, so there is not much point in using large detailed images. If the named icon is not found in your cache of files, a placeholder icon will be shown.<br/><br/>Note that this overrides any implicit `{tag}` icon.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| `{variations:a,b,c,...}`                                                                                                                                                                                                                                               | Defines named song variations, separated by commas. This tag should exist at an early point in your song file, and must appear on its own line with no other content or tags. Note that variation names defined in `{variations}` cannot end with `?`.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| `{varx_start:a,b,...}` `{varx_end}` `{varx_stop}` `{var_start:a,b,...}` `{var_end}` `{var_stop}`                                                                                                                                                                       | Defines “variation exclusion” sections. Lines between the `{varx_start}` and `{varx_stop/varx_end}` tags are discarded when performing any of the named variations. The “variation inclusion” tags (`var_start` and `var_stop/var_end`) are included for convenience. Internally, they are converted to exclusion tags with an “opposite” set of variation names. These start and end tags must each appear on their own line with no other content or tags.<br/><br/>Variation names in these tags can end with `?` to mark them as optional (e.g. `{var_start:Acoustic?}`). If an optional variation name ends with `?` and is not defined in the song's `{variations}` tag, no error is generated: for `var_start` the section is ignored (excluded), and for `varx_start` the section is included. Any `{audio}` or `{image}` tags inside an optional variation section are automatically treated as optional.                                                                                                                                                                                        |
| `{with_midi_device:a,b,...}` `{end_with_midi_device}` `{without_midi_device:a,b,...}` `{end_without_midi_device}`                                                                                                                                                      | Defines sections that are included or excluded depending on which MIDI devices are currently connected when the song is loaded. Either a device's hardware/system name or its user-defined alias name (from Android settings) can be specified (case-insensitively). The connection check is only performed when the song is loaded/initialized; devices connecting or disconnecting afterwards will not affect the loaded song. These start and end tags must each appear on their own line with no other content or tags.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| `{user_start:a,b,...}` `{start_of_user:a,b,...}` `{user_end}` `{user_stop}` `{end_of_user}` `{userx_start:a,b,...}` `{userex_start:a,b,...}` `{start_of_user_exclusion:a,b,...}` `{userx_end}` `{userx_stop}` `{userex_end}` `{userex_stop}` `{end_of_user_exclusion}` | Defines sections that are included or excluded depending on the configured “User Name” preference (case-insensitive, comma-separated user names). Lines between `{user_start}` and `{user_end}`/`{user_stop}` are only included when the configured user name matches one of the listed names (and are excluded if no user name is set). Conversely, lines between `{userx_start}` and `{userx_end}`/`{userx_stop}` are excluded when the configured user name matches one of the listed names (and are included if no user name is set). These start and end tags must each appear on their own line with no other content or tags, and they can be nested with `{var_start}`/`{varx_start}` and `{with_midi_device}`/`{without_midi_device}` sections.<br/><br/>Note that song-level metadata tags (`{title}`, `{artist}`/`{subtitle}`, `{year}`, `{rating}`, `{variations}`, `{icon}`, `{tag}`, `{filter_only}`, and MIDI trigger tags) are not permitted inside conditional sections (`{var_start}`, `{varx_start}`, `{with_midi_device}`, `{without_midi_device}`, `{user_start}`, `{userx_start}`). |
| `{transpose:value}`                                                                                                                                                                                                                                                    | Transposes all chords by the given amount. The `value` can be a number of semitones to shift by (from -11 to 11), or a new key signature, in which case the chords will be shifted from the song key (defined by `{key}`, or estimated from the first chord) to the target key. _Note that this tag only affects chords that are on or after the line that the {transpose} tag is defined on._                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `{chord_map:x=y}`                                                                                                                                                                                                                                                      | Adds a new mapping to the chord map. Any chords with names that _exactly_ match the value of `x` will be changed to the value of `y`. As with `{transpose}`, this only affects chords on or after the line that the `{chord_map}` tag is defined on.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| `{capo:n}` `{manual_transpose:n}`                                                                                                                                                                                                                                      | Defines the capo (or manual transpose) required to perform the song. By defining this, you allow BeatPrompter to derive the key of the song more accurately. You can also configure the app to show the capo setting on the title screen of the song. Value should be between 0 and 12, inclusive.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| `{no_chords}`                                                                                                                                                                                                                                                          | If this tag is encountered, then from this line onwards, all `[chord]` tags are ignored.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| `{mute}`                                                                                                                                                                                                                                                               | If this tag is encountered, then from this point onwards, all audio events (music tracks and metronome clicks) are suppressed.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `{var:name,value}` `{variable:name,value}`                                                                                                                                                                                                                             | Defines an ad-hoc variable that can be substituted later using `[[name]]` or `[[name?]]`. Variable names must start with a letter and cannot end with `?`. Redefining a variable overwrites any previously defined value for subsequent lines.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `{start_of_tab}` `{sot}` `{end_of_tab}` `{eot}`                                                                                                                                                                                                                        | Defines a section of guitar tablature. Optional mode and step delay parameters: `{sot:static}` (default static staff) or `{sot:animated, 300}` (animated fretboard sequence loop with 300 ms step delay; default delay is 400 ms; valid range: 50 ms to 5000 ms). Loops after `delay * 2` ms. Timing tags (commas, `{bars}`, `{bpm}`, etc.) may appear on the `{sot}` line, but no lyrics, chords, or `{image}` tags are allowed on it. `{end_of_tab}`/`{eot}` must appear on its own line with no other content or tags. Everything between `{sot}` and `{eot}` is rendered as a tab graphic.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| Other tags                                                                                                                                                                                                                                                             | Other tags, even those used by similar apps, are ignored. Not many of them are applicable to the functionality of BeatPrompter. BeatPrompter is geared towards live performance, so showing things like lengthy “tab” notations or illustrative chord fingering diagrams is not really practical.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |

## Files

BeatPrompter reads files from various different storage systems. The currently supported systems
are:

- [Google Drive](https://www.google.com/drive/)
- [Dropbox](https://www.dropbox.com/)
- [Microsoft OneDrive](https://onedrive.live.com/about/en-gb/)
- [GitHub](https://github.com/) (public or private repositories owned by your account, using each repository’s default branch)
- Local device storage

> Google Drive will only be available if Google Play Services are installed and available, and you
> may find that you will need to manually grant BeatPrompter access to your files using the
> Permissions settings.

Before it can download your data, you must tell BeatPrompter where your data is stored.

1. Go to the `Settings` > `Files` page.
2. Select `Storage System`. You will be prompted to choose which of the available systems you want
	 to use.
3. Select `Storage Folder`.
	- If this is the first time you have done this, you might see one or more security prompts
		asking
		you to verify that you want to allow BeatPrompter to access your storage. You have to agree to
		this in order to use BeatPrompter.
	- Depending on what storage system you are using, you may also see a prompt asking you to choose
		a
		user account. You should respond appropriately.
4. If BeatPrompter successfully connects to your storage, then all being well, you should see a
	 folder browser. Browse to the location where your files are stored and press OK.
5. BeatPrompter can now download your data. From the main app menu, select `Synchronize Files` from
	 the menu. The amount of time that this process takes will depend on the type of storage that you
	 are using, and the volume of data and the speed of the connection.

> ℹ️ **Note that, if using Google Drive, your song files don’t have to be stored as .txt, or
.chopro, or any particular text format.** Any format that can be interpreted as text can be used,
> including the Google Docs format. This format is particularly useful, as you can create and edit
> these files directly in the Google Drive app. Also, if you find the `{tags}` and annotations
> annoying when you are simply sight-reading your files, you can reduce their size to near-zero, or
> change their color to white/near-white so that they are largely invisible: BeatPrompter will still
> see them!

> ⚠️ In Dropbox, OneDrive and GitHub, your song files must be plain text (.txt) files.

Once all the data has been downloaded, the BeatPrompter app will scan the downloaded files and
present you with a list of usable songs.

> ⚠️ Note that song files that do not contain a title (specified with `{title}` or `{t}`) will **not
> ** be listed.

## Song List Filter

The filter dropdown allows you to filter/change the list of items that are displayed.

There are various types of filters:

- The "All Songs" filter will show all songs (apart from those that have been marked as "filter
	only",
	or are contained within a folder that has been marked as "filter only").
- The "Temporary" filter will only show songs that have been added to the temporary song list.
- Folder filters will only show songs from the chosen folder (and its subfolders).
- Tag filters allow you to include (✓) or exclude (✕) songs/variations with the selected tag (s).
- Variation filters allow you to include (✓) or exclude (✕) songs with the selected variation (s).
- Set list filters will only show songs contained in the selected set list.
- The "Fragments" filter will list song fragment files (long-press a fragment to force-refresh or
	edit it in the cloud).
- The "MIDI Aliases" filter will list MIDI alias files.
- The "MIDI Commands" filter will list all MIDI commands (e.g. aliases with no parameters that have
	marked as commands).
- The "Ultimate Guitar" filter will list all songs from Ultimate Guitar that are returned by the
	search (based on what you enter into the search text box).

__Note that multiple tag and variation filters can be selected simultaneously.__

- Tap a tag or variation once to **include** it (✓), a second time to **exclude** it (✕), and a
	third time to clear it. The dropdown title is shown in _italics_ whenever any tag or variation
	inclusions/exclusions are active.
- Filters are evaluated **per variation**: a song stays in the list as long as at least one of its
	variations matches _any_ included tag (if any are included), _any_ included variation (if any are
	included), and has _none_ of the excluded tags or variations.
- When you tap a song to play it, BeatPrompter will automatically pick an eligible variation
	(keeping the default variation if it is eligible, otherwise the first eligible variation), so
	excluded variations or variations carrying excluded tags are not played by a short tap. Set list
	entries that specify a fixed variation are never changed to a different variation by filters.

## Single File Refresh

If you make a change to a file, then there is a simple way to update that one song, rather than
doing a full synchronization. Long-press the song in the song list, and you will see this menu:

![Song Options](../media/songOptions.png)

Choosing “Force refresh (song file only)” will re-download the song file from the cloud storage.

Choosing “Force refresh (including dependencies)” will re-download the song file and any
accompanying audio/image files from the cloud storage.

If you are currently displaying a set list, a third option of “Force refresh of set list” will be
available, and will re-fetch the current set list file.

> These options are especially useful for Google Drive users, as small modifications to files
> sometimes take several minutes before they are reflected in the last-modified date of the file,
> meaning that a normal synchronization does not see the file as having changed.

## Editing Files

If the currently-selected storage system supports editing files, you will see one or more “edit”
options on the long-press menu. Selecting these will launch a cloud-specific text editor, allowing
you to make changes. Note that, by doing this, you are editing the **remote cloud version of the
file**, and will still have to refresh/sync your file to see any changes in BeatPrompter.

> ⚠️ Making lengthy edits on a mobile device is not really recommended! This function is really just
> included for making small corrections to existing files.

## Settings

BeatPrompter has an extensive set of preferences which allow you to customize the app to suit your
needs. You can access the preference settings from the main app menu, by simply selecting
“Settings”. Here are full descriptions of each preference section, and the preferences contained
within.

| Section         | Description                                                                                                                                                                                                                  |
|-----------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Files           | In this page, you set up the storage system (Google Drive, Dropbox, OneDrive, GitHub or Local) that you want to use, and tell BeatPrompter what folder it should fetch your song data from.                                  |
| Song List       | These options control the appearance of the main list of songs.                                                                                                                                                              |
| Song Display    | These options control the appearance and behaviour of the song display screen.                                                                                                                                               |
| Audio           | These options control how BeatPrompter plays audio.                                                                                                                                                                          |
| MIDI            | These settings control how BeatPrompter sends, or responds to, MIDI messages via USB. See [separate MIDI documentation](./MIDI.md) for details.                                                                              |
| Bluetooth       | These options control the Bluetooth communication between multiple band members who are using the app. **If this section is disabled, you will probably have to enable the Bluetooth permission in the Permissions screen.** |
| Permissions     | Allows you to grant additional permissions to the app.                                                                                                                                                                       |
| Buy Me A Coffee | This will open a webpage where you can buy me a coffee. I recommend that you should use this option as often as possible.                                                                                                    |

## Settings - Files

| Setting            | Description                                                                                                                                                                                                                             |
|--------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Storage System     | This has five options: Google Drive, Dropbox, Microsoft OneDrive, GitHub, or Local Storage. Choose the one that your song files are stored in. ⚠️ **Note that Local Storage is only available if enabled via the Permissions settings.** |
| Storage Folder     | This option allows you to choose the folder that your songs are in. When you first select this option, you may be prompted to permit BeatPrompter to access your storage.                                                        |
| Include Subfolders | Determines whether files within subfolders will also be fetched.                                                                                                                                                                 |
| Clear Cache        | Pressing this will delete all downloaded files.                                                                                                                                                                                  |

## Settings - Song List

| Setting                           | Description                                                                                                                                                                                                                                                                                                                                                                     |
|-----------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Show scroll style icons           | If this preference is set, then the scroll-style indicators (the drum and/or the document) will be shown in the song list. If you don’t want to see these, switch this preference off.                                                                                                                                                                                          |
| Show music icon                   | If this preference is set, an icon against each song will indicate whether it has a backing track or not. If you don’t want to see this, switch this preference off.                                                                                                                                                                                                            |
| Bigger text                       | Displays the song list in larger text. Best suited to larger display devices like tablets.                                                                                                                                                                                                                                                                                      |
| Show key                          | The key of the song (either calculated from the song chords, or explicitly defined by a `{key}` tag) will be shown next to each song in the list.                                                                                                                                                                                                                               |
| Show rating                       | The rating of the song will be shown next to each song in the list.                                                                                                                                                                                                                                                                                                             |
| Show year                         | The year of release of the song will be shown in the list (if defined).                                                                                                                                                                                                                                                                                                         |
| Song icon display position        | Where/whether to show song icons (if defined)? You can choose “None” to never show song icons, “Left” to display any icons to the left of the song title, “Icon Section, Left” to display the song icon as the leftmost icon in the icon section (to the right of the song title), or “Icon Section, Right” to display the song icon as the rightmost icon in the icon section. |
| Clear tags when filter changes?   | When you change the “main” filter (folder/setlist/etc), all selected tag filters will be cleared. If you’d prefer to keep them selected as you move between folders, switch this off.                                                                                                                                                                                           |
| Include variations in filter list | If selected, variations will be included in the filter list.                                                                                                                                                                                                                                                                                                                    |

## Settings - Song Display

| Setting                                | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
|----------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Colors                                 | In this preference page, you can define the colors that the app will use for various display elements.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| Font sizes                             | In this preference, you can define the minimum and maximum font size that BeatPrompter will use to display song lyrics and chords, as well as the font and element size for guitar tablature graphics. If you set the minimum font size to too large a value, then you might find that song lines start to get broken up across multiple lines. You can define different minimum and maximum values for beat-scrolling mode and smooth-scrolling mode, as it may be preferable to have smaller text in smooth-scrolling mode, due to the timing of the scrolling being less precise. You can also tell BeatPrompter to always use the beat-scrolling font size preferences for all songs, if you are not interested in this feature.                             |
| Preferred variation                    | When you load a song normally, the variation that matches this value will be loaded. If no variations match this value, then the first variation is loaded as normal.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| Background pulse                       | Enable or disable the background pulse in beat mode.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| Show scroll indicator                  | Enable or disable the marker that appears in beat mode that shows when the display will scroll to the next line.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| Full width guitar tabs                 | Controls whether guitar tablature graphics extend across the full width of the screen, or fit compactly to the information. Defaults to true (full width).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| Use display cutout area                | If selected, the song display will extend into the camera cutout / notch area to use the full screen (in both portrait and landscape orientations). Defaults to false.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| Beat counter text overlay              | What text (if any) to show over the top of the beat counter. Options are nothing (default), the song title, or the current time.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| Show song key on title screen          | The key of the song (either calculated from the song chords, or explicitly defined by a `{key}` tag) can be shown on the title screen if this is selected.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| Show song BPM on title screen          | If selected, the first BPM setting encountered in the song file will be displayed on the song title screen. You can choose to display the exact BPM, or rounded to an integer in case it is fractional.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| Show capo setting on title screen      | If selected, the value of the `{capo:n}` tag will be shown on the title screen (if defined). Songs played from the Ultimate Guitar filter always display their capo setting on the title screen regardless of this preference.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| Show chords                            | Enable or disable the display of chords.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| Always Show Sharp Chords               | Any flat chords will be converted to appropriate sharp chords. Some musicians prefer this. This preference only applies to valid chords.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| Display Unicode Accidentals            | Any “b” or “#” characters in chords will be replaced with “♭” or “♯” symbols. This preference only applies to valid chords.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| Trim trailing punctuation              | If a line ends with a single comma or full-stop character, it will be removed.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| Use Unicode ellipsis                   | Sequences of exactly three dots in a file will be replaced by the Unicode ellipsis character (…). Note that, on some systems, this doesn’t look very different.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| Highlight current line                 | If selected, the line which is currently being performed will be highlighted with the user-defined color. Only applicable in beat scrolling mode.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| Show page down scroll position markers | Enable or disable the markers that indicate where the display will scroll to when you press page down (manual mode only).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| Highlight start of beat sections       | In mixed-mode (a song that contains `{beatstart}`/`{beatstop}` tags), you can decide whether or not to highlight the start of the beat sections in the user-defined color.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| Default count-in                       | If a song uses beat scrolling, and does not explicitly contain a {count} tag, then this preference defines how many bars of count-in rhythm will be played before the song starts.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| Comment Display Time                   | Comments that appear while the song is playing will appear at the foot of the screen for a specified number of seconds, depending on the value of this preference. If another comment is triggered before this time is up, the old comment is replaced.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| User Name                              | Identifies the current user/role (e.g. “Bassist”) for band setups where multiple people have their own BeatPrompter display. This operates in conjunction with `{user_start}`/`{userx_start}` conditional sections, `{c@User:...}`/`{comment@User:...}` audience-targeted comments, and the `[[user]]` placeholder. When set, you will only see comments that either have no defined special audience or target your user name, and any `{user_start}`/`{userx_start}` sections in songs will be included or excluded accordingly. User names cannot contain commas. Changing this setting triggers a re-parse of cached song files.                                                                                                                             |
| Controls during performance            | You can configure the behavior of clicking/swiping the song display screen. If you are using BeatPrompter in a performance scenario, it may be preferable to restrict the functionality while the song plays, in case an accidental touch ruins your performance. The options available are:<br/><br/>**Scrolling, pausing, restarting** = you can scroll around the song, pause and restart. NOTE: In manual scrolling mode, scrolling is always enabled.<br/><br/>**Volume** = swiping up and down on the screen will adjust the volume of the backing track. Alternatively, tapping in the top or bottom half of the screen will increase/reduce the volume by 5% each time.<br/><br/>**Nothing** = all screen controls are disabled while a song is playing. |
| Automatically Play Next Song           | When a song ends, it can move on to the next song automatically based on what you choose for this option.<br/><br/>**Always** = Always move to the next song<br/><br/>**Never** = Never move to the next song, always return to the song list.<br/><br/>**Set Lists Only** = Move to the next song if you are playing a set list.                                                                                                                                                                                                                                                                                                                                                                                                                                |
| Mimic Band Leader Display              | If you are a “band member” synced to the leader via Bluetooth, and the band leader starts a song in manual mode, then if this preference is set, your display will attempt to mimic the orientation and font sizes of the leader. Due to the variety of screen width-to-height ratios, this will probably not yield a “perfect” match, but should hopefully be “close enough for jazz”.                                                                                                                                                                                                                                                                                                                                                                          |
| Proximity Sensor Scrolls Page          | If selected, the proximity sensor on your device can be used to trigger a “page down” event.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| Any other key is page-down             | If selected, any other keyboard event received (for example, from a Bluetooth keyboard) will be treated as a page-down keypress.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| Manual Mode                            | If selected, all songs will, by default, play in manual scrolling mode with no backing track. This is a handy shortcut setting for when your drummer actually shows up.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |

## Settings - Audio

| Setting              | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
|----------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Audio Player         | You can control what component is used internally by the app for audio playback. The choices are the standard Android [MediaPlayer](https://developer.android.com/guide/topics/media/platform/mediaplayer), or [ExoPlayer](https://developer.android.com/guide/topics/media/exoplayer). I have found that, on more modern devices, ExoPlayer gives much better accuracy when starting audio tracks from a non-zero time offset. Basically, if you’re having trouble with one, maybe try the other.                                                                                               |
| Default track volume | When a song has a backing track, it will, by default, play at this volume. Note that this is also constrained by the main volume control on your device, so setting this to 100% will only play at 100% of the current media volume setting.<br/><br/>Tip: if you use BeatPrompter in a performance environment, set this to 75-80%, and set “Controls During Performance” to “Volume”. This way, if you find one of your backing tracks is a little too loud, or too quiet, you can quickly adjust the volume on-the-go with a couple of taps.                                                  |
| Metronome click      | You can tell BeatPrompter to generate a metronome-style click (actually more like a closed hi-hat tap) in time to the beat. Your options are:<br/><br/>**On** = the click will play on every beat<br/><br/>**On when no backing track** = if there is no backing track to play, this behaves like the “On” option. Otherwise, it is “Off”.<br/><br/>**Off** = the click will never play<br/><br/>**During count-in** = the click will only play during the {count} beats.<br/><br/>In manual mode, a constantly-on metronome can be “reset” by tapping the screen.                               |
| Mute                 | If selected, no audio tracks or metronome clicks (apart from count-in) will play, regardless of other settings.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| Audio Latency        | If you are playing your audio through a device that adds latency, you can compensate for it with this setting. If set to a value greater than zero, the app audio will start playing slightly earlier than the other song events (beats, etc).                                                                                                                                                                                                                                                                                                                                                   |
| Always use auto-sync | If selected, Auto-Sync is automatically enabled whenever you play a beat-scrollable song variation with a backing track (and the ad-hoc “Sync BPM to audio” checkbox is hidden from the Play Options dialog).<br/><br/>**Use at your own risk:** analyzing the backing track adds extra loading time before each song starts, and automatic beat tracking may occasionally drift on sparse, quiet, or rhythmically ambiguous tracks. For live performances, it is safer to run **Attempt auto-sync…** in advance, verify the timing, and save the generated `{bpm}` changes into your song file. |

## Settings - MIDI

[See separate documentation](./MIDI.md)

## Settings - Bluetooth

| Setting                | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
|------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Bluetooth Mode         | Options are:<br/><br/>**None**<br/>**Band Leader (server)**<br/>**Band Member (client)**<br/><br/>If you are the “Band Leader”, then users with a mode of “Band Member” will automatically connect to your device via Bluetooth (if your devices are paired). The actions of the band leader that are mirrored on connected users devices are:<br/><br/>**Selecting, starting and stopping a song.**<br/>**Scrolling**<br/>**Pausing and restarting a song in progress.** |
| Band Leader Device     | If you are operating as a “band member” in a Bluetooth-synced group, choose the band leader’s device from the list here. If it does not appear here, you should pair your devices using the Bluetooth functionality of the operating system.                                                                                                                                                                                                                              |
| Bluetooth MIDI Devices | This setting allows you to choose which paired Bluetooth devices BeatPrompter should attempt MIDI communication with.                                                                                                                                                                                                                                                                                                                                                     |

## Settings - Permissions

| Setting   | Description                                                                                                                                                                                                                                                                                                                   |
|-----------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Bluetooth | To use BeatPrompter in a group context, or to use Bluetooth MIDI, your devices need to communicate via Bluetooth. On Android 12 (or later) devices, you will need to manually grant BeatPrompter the permission to use Bluetooth. If this is not granted, the Bluetooth settings screen will be disabled.                     |
| Storage   | If you want to use locally-stored files, you must grant BeatPrompter the ability to read your local storage. If this is not granted, only cloud storage will be available. ⚠️ **Note that Android 12 (and later) devices have heavily restricted this permission, and it may not be possible to grant, even if you want to.** |

> Each permission is shown as “Granted” or “Denied”. If the permission is currently Denied, clicking
> on it should start the permission-granting process. If you want to revoke previously-granted
> permissions, uninstall and re-install the app.

## Bar precedence

If multiple “number of bars” tags exist on one line, the precedence order is (in descending order of
precedence):

1. Shorthand commas
2. `{bars:n}` or `{b:n}`
3. `{bpl:n}` (though, of course, this affects subsequent lines)

## Variables & placeholders

Text of the form `[[...]]` is considered to be a placeholder, and will be replaced with the
corresponding variable value (case-insensitive). Appending `?` (e.g. `[[user?]]`) marks a
placeholder as optional so it resolves to an empty string instead of triggering a parser error when
unset. Ad-hoc variables can be defined with `{var:name,value}` (or `{variable:name,value}`), and
the following built-in variables are also provided automatically:

| Variable                  | Description                                                                                                                                                                                            |
|---------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `title`                   | The song title defined by `{title}`.                                                                                                                                                                   |
| `symtitle`                | The song title with whitespace and invalid filename characters removed. Unlike other built-in variables, this can be overridden with `{var:symtitle,...}`.                                             |
| `user`                    | The configured “User Name” preference. Use `[[user?]]` to default to an empty string when no user name is set.                                                                                         |
| `variation`               | The name of the currently active variation, or “Default” if no variations are defined. Cannot be used inside `{variations}` or in an `{audio}` tag that implicitly defines variations.                 |
| `key`                     | The song/variation’s key with ASCII accidentals (e.g. `A#`, `Ebm`, `CM`), taken from `{key}` or calculated from the chords and updated by any `{transpose}` tag or Play Song dialog transpose setting. |
| `keyUnicode`              | Same as `key`, but using Unicode accidentals (`♯`/`♭`, e.g. `A♯`, `E♭m`).                                                                                                                              |
| `keyTonic`                | The tonic note of the key without major/minor mode (e.g. `Eb`, `A#`), using ASCII accidentals.                                                                                                         |
| `keyTonicUnicode`         | Same as `keyTonic`, but using Unicode accidentals (`♯`/`♭`, e.g. `E♭`, `A♯`).                                                                                                                          |
| `keyMode`                 | The major/minor mode of the key: `""` for default major, `m` for minor, or `M` for an explicitly-defined major key (e.g. `CM`, `Cmaj`, `Cmajor`).                                                      |
| `keyModeName`             | The full name of the key’s major/minor mode: `Major` or `Minor`.                                                                                                                                       |
| `relativeKey`             | The relative minor/major key with ASCII accidentals (e.g. `Am` for `C`, `Gb` for `Ebm`, `D#m` for `F#`).                                                                                               |
| `relativeKeyUnicode`      | Same as `relativeKey`, but using Unicode accidentals (`♯`/`♭`, e.g. `G♭`, `D♯m`).                                                                                                                      |
| `relativeKeyTonic`        | The tonic note of the relative key without major/minor mode (e.g. `A`, `Gb`, `D#`), using ASCII accidentals.                                                                                           |
| `relativeKeyTonicUnicode` | Same as `relativeKeyTonic`, but using Unicode accidentals (`♯`/`♭`, e.g. `A`, `G♭`, `D♯`).                                                                                                             |
| `relativeKeyMode`         | The major/minor mode of the relative key: `m` when the song key is major, or `""` when the song key is minor.                                                                                          |
| `relativeKeyModeName`     | The full name of the relative key’s major/minor mode: `Minor` when the song key is major, or `Major` when the song key is minor.                                                                       |
| `bpm`                     | The initial `{bpm}` value of the song/variation (without trailing `.0`, e.g. `120` or `123.6`), or `0` if no `{bpm}` is defined.                                                                       |
| `bpmInteger`              | Same as `bpm`, but rounded to the nearest integer (e.g. `123.6` becomes `124`), or `0` if no `{bpm}` is defined.                                                                                       |

## Manual Mode

If a song has no defined timing information (either `{bpm}` or `{time}` tags) then it will only
operate in manual mode. In this mode, the song will not scroll or progress automatically, and you
can only scroll manually in the normal way.

However, if you have a Bluetooth pedal you can use manual mode to perform songs without encoding
timing into them, scrolling the screen with your pedal as necessary.

If you are using the metronome-click in manual mode, tapping the screen will “reset” the click.

## Bluetooth pedals

BeatPrompter can make use of Bluetooth pedal devices, such as AirTurn, etc.

If a song is at the title screen, pressing any pedal will move to the song view.

In beat scrolling or smooth scrolling mode, if a song is unstarted or paused, pressing any pedal
will start or resume the song.

If a song is being displayed in manual scrolling mode, then you can use a pedal device to scroll the
display, either by:

- a line at a time (using the up-arrow/down-arrow mode of the device), or
- a page at a time (using the page-up/page-down mode).

You can also use the pedal to control the volume of any backing tracks while they are playing.

- In beat scrolling or smooth scrolling modes, any of the pedal modes will control the backing track
	volume, raising or lowering the volume by 5% with each press.
- In manual scrolling mode, the volume is controlled by the left/right arrow function of the pedal
	device.
- In manual scrolling mode, if it is not possible to scroll any further, then three quick presses of
	the “down” pedal will take you back to the song list screen (or if you are currently using a set
	list, to the next song).

Consult your pedal documentation for instructions on how to change the mode of your pedal.

Alternatively, if you are too cheap to buy a Bluetooth pedal, consider using the “Proximity sensor
scrolls page” preference.

## Song Variations

For each song, you can define named variations, and each variation can use a subset of the lines in
the song. For example, you might want a song to include a long instrumental section suitable for a
guitar solo when performing with a band, but not when you are performing a solo acoustic version. To
achieve this, you define variations.

The `{variations}` tag should appear near the start of your song file, containing a comma-separated
list of variation names. For example:

```
{variations:Full Band, Acoustic Duo, Acoustic Solo}
```

Now, you can define sections that are excluded for certain variations. In the section you want to
exclude for one or more particular variations, you would use:

```
…
{varxstart:Acoustic Duo, Acoustic Solo}
… section of song that will be excluded for acoustic performances …
{varxend}
…
```

The lines between the `{varxstart}`/`{varxend}` tags (including the lines that the tags are on) will
be ignored when you select to play the “Acoustic” variations.

You can also mark variation names in `{varstart}` or `{varxstart}` tags as optional by appending `?`
to the variation name (e.g. `{varstart:Acoustic?}`). If an optional variation name is not defined in
the song's `{variations}` tag, no error will be raised: `{varstart}` sections will be ignored and
`{varxstart}` sections will be included. This is especially useful in shared song fragment files.

If you load a song using the normal single-tap from the song list, the “default” variation is
played, which is the first named variation (in the above example, this would be “Full Band”). To
play a specific named variation, use the long-press dialog.

### Song Variations and `{audio}` Tags

If multiple `{audio}` tags are found on a line (and it must be the **same line**), it is assumed
that each tag corresponds to a variation. They are associated in order, i.e. the first audio tag is
associated with the first named variation, and so on. When you select a named variation to play,
only the audio tags that correspond with that variation will be used.

If you define multiple audio tags without first defining named variations, the audio file names will
implicitly be used as the variation names.

If you define more audio tags than variations, the leftover tags will be ignored, and you will see
an error on the song title screen.

If you define fewer audio tags than variations, the last audio tag in the line will be used for all
remaining variations.

For that have no related audio, you can use `{audio:none}`.

## Song Fragments

You can define song fragment files by starting a file with `{fragment:name_of_fragment}`. Everything
after this is the fragment content.

You can include fragment content into a song file by using `{include:name_of_fragment}`. Fragment
names in `{include}` tags can end with `?` to mark them as optional (e.g.
`{include:name_of_fragment?}`). If an optional fragment does not exist, no error is generated.

Any fragment named `Global` (case-insensitive) is automatically included at the beginning of every
song file (via an implicit `{include:Global?}`). This is ideal for defining global variables or
common setup tags once for all your songs.

You can also pass positional parameters in `{include}` tags, e.g.:

`{include:name_of_fragment, param1, param2}`

Inside the fragment, `[[%1]]` and `[[%2]]` will be replaced with `param1` and `param2`. You can mark
positional placeholders as optional by appending `?` (e.g. `[[%1?]]`). Optional placeholders default
to an empty string if unsupplied, while required placeholders (e.g. `[[%1]]`) trigger a parser error
if unsupplied.

This allows you to define commonly-used sets of tags once, and dynamically include them in each
file.

Combining song fragments with `[[placeholders]]` can be very useful. When performing a "Force
refresh (including dependencies)" operation on a song, all referenced fragment files (including
nested fragment files) are included as dependencies and refetched.

> ⚠️An `{include}` tag must appear on its own line with no other text, chords, or tags (including
> other `{include}` tags). Placing other content on the same line as `{include}` will report a
> parsing error.

## Guitar Tablature

BeatPrompter is intended for live performance use, whereas guitar tablature is a learning tool.
While _short_ pieces of guitar tab can serve as a useful reminder when performing live, lengthy
sections are best kept offscreen to avoid clutter and maintain smooth scrolling.

You can define a section of guitar tablature using `{start_of_tab}` (or `{sot}`) and `{end_of_tab}`
(or `{eot}`):

```custom
{sot}
e|----------8-9-10/------------------------------------|
B|------6-8---------12b14r12-14-14-14------------------|
G|--5-7------------------------------------------------|
{eot}
```

Everything between `{sot}` and `{eot}` is converted into a guitar tab graphic, and any other text or
chords on those lines are ignored. Fret numbers can be specified as standard digits (e.g. `5`, `12`)
or single uppercase letters for frets 10+ (`A`=10, `B`=11, `C`=12, `D`=13, `E`=14, etc.). Technique
indicators (`h`, `p`, `/`, `\`, `b`, `r`) must be lowercase. All timing information (commas, `{b}`,
`{bpm}`, etc.) for a tab section must be defined on the `{start_of_tab}` line (e.g. `,,,{sot}`).
Placing timing tags or commas on the `{end_of_tab}` line will raise a parser error.

### Tab Modes (`static` vs `animated`)

You can specify the display mode in the `{start_of_tab}` tag:

- **Static mode** (`{sot:static}` or `{sot}`, default): Renders a standard static tab staff showing
	string names on the left, horizontal string lines, fret numbers, and technique markers. Note that
	only a subset of common tab technique markers are supported: hammer-ons (`h`), pull-offs (`p`),
	slides (`/`, `\`), bends (`b`), and releases (`r`).
- **Animated mode** (`{sot:animated}` or `{sot:animated, 300}`): Displays a fretboard
	grid and animates the note sequence from left-to-right in a continuous loop.
	- An optional second parameter specifies the animation step delay in milliseconds (e.g.
		`{sot:animated, 300}`; default is 400 ms, valid range 50 ms to 5000 ms).
	- Notes played simultaneously (chords/dyads) animate together in unison.
	- The first note of the sequence is highlighted in a distinct color, slide notes move smoothly
		along string lines, bend notes rise, and repeated notes briefly re-attack.
	- The animation loops continuously, pausing for `delay * 2` milliseconds between loop restarts.

## Auto-Sync

Backing tracks recorded by real musicians often drift slightly in tempo over the course of a song,
requiring manual `{bpm}` adjustments throughout the song file to stay locked to the beat. The
**Auto-Sync** feature analyzes the backing track's beat onsets and automatically calculates local
`{bpm}` adjustments to track that drift.

> **Important:** Auto-Sync only fine-tunes `{bpm}` values on a song file that is **already**
> beat-mapped for BeatPrompter. It does **not** listen to vocals or automatically synchronize plain
> pasted lyrics/chords to an audio file.

There are two ways to use Auto-Sync from the song long-press menu (for songs that have a backing
track):

- **Play ... → Sync BPM to audio**: Applies audio-guided BPM adjustments on the fly for that
	playback session so you can test the timing live without changing your song file. You can also
	add `{auto_sync}` (or `{autosync}`) to a song or variation to enable this by default for songs
	you know work well with Auto-Sync, or enable **Settings → Audio → Always use auto-sync** to
	activate it automatically for every compatible song variation (hiding the ad-hoc checkbox from
	the Play Options dialog). **Use at your own risk:** running auto-sync on the fly adds loading
	delay before every song and automatic beat tracking is not guaranteed to be accurate on every
	track; for live gigs, prefer running **Attempt auto-sync…** beforehand and saving verified `{bpm}`
	tags into your song file.
- **Attempt auto-sync…**: Analyzes the backing track offline and generates an updated version of
	the song file with the calculated `{bpm}` tags inserted, updated, or removed.
	- If the song has multiple variations with audio tracks, you will first be asked which variation
		to analyze.
	- The output preserves your original song file structure — conditional section tags (`{varstart}`/
		`{varend}`, `{userstart}`/`{userend}`, `{with_midi_device}`/`{end_midi_device}`),
		`{include}` directives, and `[[placeholders]]` are **not** resolved or stripped out. Only lines
		in the main song file that are active for the selected variation (and current user / connected
		MIDI devices) have their `{bpm}` tags updated; excluded conditional sections and included
		fragment files are left untouched. If your song has multiple variations with different tempos
		or backing tracks, review the output and wrap any variation-specific `{bpm}` changes as needed.
	- Timing, audio, structural, and paired-tag imbalance errors (in the song or any included
		fragments) must be fixed before auto-sync will run. Non-timing errors that cannot affect beat
		timing (such as unknown MIDI tags, missing image files, or invalid metadata values) do not
		block auto-sync and are reported as warnings alongside the result.
	- Once complete, any warnings (including excused non-timing errors and audio coverage warnings,
		such as song lines extending past the end of the audio track or significant leftover beats in
		the audio after the final line) are shown in a scrollable dialog alongside a **Copy to
		clipboard** button so you can easily update your original song file.

### What Auto-Sync Does Not Do

- **It does not align plain lyrics or chords to audio**: You cannot simply copy and paste lyrics
	from the web, attach an MP3/WAV, and expect BeatPrompter to figure out when each line is sung.
	Auto-Sync has no speech/vocal recognition and does not read your lyrics.
- **It does not add or fix beat counts, pauses, or audio offsets**: Your song file must already be
	properly structured for beat-scrolling mode — with the correct number of beats/commas on every
	line, accurate `{time}` signatures, `{pause}` tags, `{scrollbeat}` markers, and the `{audio}`
	tag positioned so beat 1 of the song lines up with the backing track. If a line has the wrong
	number of beats, Auto-Sync will not correct the beat count (and may distort nearby `{bpm}`
	values trying to compensate).
- **It does not detect tempo from scratch or track large unauthored tempo jumps**: You must still
	author an initial `{bpm}` tag (and approximate `{bpm}` tags wherever the song intentionally
	changes tempo by more than ±15%).
- **It cannot reliably track free-time / rubato or beatless passages**: Auto-Sync works by detecting
	rhythmic beat onsets (drums, bass, strumming, etc.). Sections with no clear pulse (such as
	rubato intros/outros or held chords) should use `{pause}` or `{beatstop}`/`{beatstart}` rather
	than expecting Auto-Sync to guess the timing.

### Requirements and Limitations

- **Requires an existing `{bpm}` tag (within ±15%)**: Auto-Sync only runs on beat-scrollable songs
	and uses the song's authored `{bpm}` values as a guide, searching within **±15%** of the
	authored BPM. Constraining the search window avoids half-time / double-time octave errors, but
	means:
	- If the song has **no `{bpm}` tag**, it is not beat-scrollable and Auto-Sync will not run.
	- If the authored `{bpm}` is **off by more than ±15%**, the tracker will not be able to reach
		the true tempo (and will typically report unsynced-line or leftover-beat warnings).
- **Audio formats**: Uncompressed WAV files are decoded directly; other common audio formats
	supported by Android (such as MP3, AAC/M4A, OGG, FLAC) are decoded internally on the device.
- **Song structure**: Respects `{beatstart}` / `{beatstop}`, `{pause}`, intentional `{bpm}`
	changes, and multiple `{audio}` tracks within a song.

## Built-in Drum Machine

BeatPrompter includes a built-in, sample-accurate drum machine that plays user-authored drum patterns
using your own drum sample audio files (WAV, MP3, M4A, OGG, FLAC). It is mutually exclusive with
`{audio}` backing tracks in the same song and uses the same backing-track volume controls (default
track volume, on-screen volume gestures, Bluetooth/hardware footpedal volume up/down, and MIDI CC
volume).

### 1. Drum Kit Files

Drum kits are defined in reusable text files (or Google Docs when using Google Drive) stored
alongside your songs and samples in your cloud or local storage:

```custom
{drum_kit:StandardRock}
{piece:kick, kick.wav, notes=35,36, volume=100}
{piece:snare, snare.wav, notes=38,40, volume=95}
{piece:hh_closed, hihat_closed.wav, notes=42,44, choke=hihat, volume=80, pan=-25}
{piece:hh_open, hihat_open.wav, note=46, choke=hihat, volume=80, pan=-25}
{piece:crash, crash.wav, note=49, choke=crash, volume=85, pan=30}
{piece:tom1, tom_high.wav, note=50, pan=-15}
{piece:tom2, tom_low.wav, note=45, pan=20}
```

- `{drum_kit:Name}` (or `{drumkit:Name}`) names the kit.
- `{piece:pieceName, sampleFile[, choke=group][, volume=0..200][, pan=-100..100][, notes=n1,n2,...]}`
  maps each drum piece name to an audio sample file in your BeatPrompter library.
- Pieces sharing the same `choke` group smoothly mute each other when triggered (e.g., a closed
  hi-hat cleanly chokes a ringing open hi-hat).
- `note=` / `notes=` / `midi=` optionally maps one or more MIDI note numbers (`0–127`) to the
  piece when playing Standard MIDI File (`.mid` / `.smf`) drum sections. Pieces without explicit
  note assignments automatically fall back to standard General MIDI (GM) drum note mappings based on
  common piece names (such as `kick`, `snare`, `hh_closed`, `hh_open`, `crash`, `ride`, etc.).

### 2. Drum Pattern Files

Drum pattern files are separate text files (or Google Docs when using Google Drive) referencing a
kit and defining sections using either ASCII step-grid notation or Standard MIDI Files
(`.mid` / `.smf`):

```custom
{drum_file:RockGroove}
{kit:StandardRock}
{bpm:120}
{fill_behavior:cycle}
{break_behavior:ring}

{intro:subdivision=4}
hh_closed: x... | x... | x... | x...

{pattern:1, subdivision=4, fills=1,2, transitions=1}
hh_closed: x.x. | x.x. | x.x. | x.x.
snare:     .... | X... | .... | X...
kick:      X... | ..x. | X... | ....

{pattern:2, subdivision=4, fills=2, transitions=1}
crash:     X... | .... | .... | ....
hh_open:   ..x. | x.x. | x.x. | x.x.
snare:     .... | X... | .... | X...
kick:      X..x | ..x. | X..x | ....

{fill:1, subdivision=4}
snare:     .... | x.x. | xxxx | XXXX

{fill:2, subdivision=4}
tom1:      .... | xx.. | .... | ....
tom2:      .... | ..xx | xx.. | ....
snare:     .... | .... | ..xx | XXXX

{transition:1, subdivision=4}
snare:     x.x. | xxxx
kick:      X... | ....

{outro:subdivision=4}
crash:     X... | .... | .... | ....
kick:      X... | .... | .... | ....
```

Any section can instead reference a cached `.mid` or `.smf` Standard MIDI File (Format 0 or 1), and
MIDI sections can be freely mixed with ASCII sections in the same drum pattern file:

```custom
{drum_file:RockGrooveMidi}
{kit:StandardRock}

{intro:midi=rock_intro.mid}
{pattern:1, midi=rock_verse.mid, fills=1, transitions=1}
{pattern:2, midi=rock_chorus.mid, fills=1, transitions=1}
{fill:1, midi=rock_fill.mid, beats=2}
{transition:1, midi=rock_transition.mid}
{outro:midi=rock_outro.mid}
```

- **Optional header defaults**: `{bpm:n}` (or `{tempo:n}`) sets the default tempo used when a Manual/Smooth song does not specify its own `{bpm}`; `{fill_behavior:cycle|random}` and `{break_behavior:ring|cut}` set the default fill and break behaviors.
- **Sections**: `{intro}`, `{pattern:id}`, `{fill[:id]}`, `{transition[:id]}`, and `{outro}` / `{end}`.
  - `midi=file.mid` (or `smf=file.smf`): loads drum Note-On hits from a Standard MIDI File in your
    library instead of an ASCII grid, preserving micro-timing and full `1–127` MIDI velocities. If a
    multi-track MIDI file contains notes on MIDI channel 10 (GM drums), only channel 10 is used;
    otherwise all note events are read. Unmapped MIDI notes are safely ignored.
  - `beats=N`: optional explicit section length in beats (`0.25–64`, useful for overriding a MIDI
    file's derived loop length).
  - `subdivision=N`: steps per beat for ASCII grid sections (default `4`, i.e. 16th notes; use `3`
    for triplets, `2` for 8th notes).
  - `swing=50..75`: optional swing percentage applied to odd steps of ASCII grid sections (default
    `50` = straight).
  - `fills=1,2`: comma-separated fill IDs associated with a pattern.
  - `transitions=1` (or `transition=none`): transition ID(s) associated with a pattern, or name a
    transition `{transition:1->2}` for a specific pattern-to-pattern transition.
- **Step grid characters** (`|` grouping bars and spaces are optional and ignored):
  - `.` or `-`: rest
  - `g` / `G`: ghost note (35% velocity)
  - `x` / `o`: normal hit (75% velocity)
  - `X` / `O`: accent hit (100% velocity)
  - `1`–`9`: explicit velocity (`1/9` to `9/9`)

### 3. Song Tags

Add drum tags to any song file (as with other tags, underscored drum tags can also be written
without underscores, e.g. `{drumpattern:1}`):

| Tag | Description |
|---|---|
| `{drums:Name}` / `{drums:Name, KitName}` | Selects the drum pattern file for the song (cannot be combined with `{audio}`). Optionally pass a second comma-separated `KitName` to override the drum kit defined by the drum file. |
| `{drum_fill_behavior:cycle\|random}` | Controls how `{drum_fill}` (without an explicit fill ID) and live MIDI fills pick from multiple associated fills (`cycle` sequentially by default, or `random`). |
| `{drum_break_behavior:ring\|cut}` | Controls whether `{drum_break}` and live MIDI breaks let ringing drums decay naturally (`ring`, default) or mute them immediately (`cut`). |
| `{drum_pattern:n}` / `{drum_pattern:n, true\|false}` | Starts or switches to pattern `n`. When no drums are playing yet, implicitly plays the drum file's `{intro}` starting on this tag's line before entering pattern `n`; on subsequent pattern changes, implicitly plays any associated `{transition}` **leading into** this line so pattern `n` starts right on the line. Pass `false` as a second parameter (default `true`) to skip the `{intro}` or `{transition}` for a seamless switch (useful e.g. for an odd-length bar). |
| `{drum_fill}` / `{drum_fill:id}` | Plays an associated fill (or the specific fill `id`) aligned to the **end of the tag's line** (so e.g. a 2-beat fill on a 4-beat line plays on beats 3–4, finishing right as the next line begins), then resumes the active pattern in phase. Supports beat offsets (`>` / `<`) such as `{drum_fill;<<}` or `{drum_fill:2;>}` to shift it earlier or later. |
| `{drum_break}` / `{drum_break:true\|false}` | Silences drum hits until beat 1 of the next loop of the active pattern. Pass `true`/`cut` to mute ringing drums or `false`/`ring` to let them ring out (overrides `drum_break_behavior`). Supports beat offsets (`>` / `<`) such as `{drum_break;<<<}` or `{drum_break:true;<<<}`. |
| `{drum_end}` | Plays the `{outro}` (if defined) and stops the drum machine. |

### 4. Live MIDI Control

You can also control the drum machine live using incoming MIDI CC messages configured in
**Settings → MIDI → MIDI Controls** (**Drum Next Pattern**, **Drum Previous Pattern**, **Drum
Select Pattern**, **Drum Fill**, **Drum Break**, **Drum End**).

In Manual or Smooth mode, any drum action tags after the start of the song are ignored, matching
how `{audio}` behaves: if an initial `{drum_pattern:n}` is placed before or on the first line, the
drums start automatically when the song is started (Smooth mode) or when the screen is tapped
(Manual mode), running at the song's BPM (falling back to the drum file's `{bpm}`, the tempo of a
referenced MIDI file, or `120` BPM if none is set); otherwise, the drum machine remains silent until
a live MIDI trigger starts it.
Similarly, in mixed-mode songs, drum action tags on manual lines (outside `{beat_start}`…`{beat_stop}`
sections) are ignored after the start of the song.

## Setlists

To create setlists (predefined lists of songs in a specific order) in BeatPrompter, simply create a
text file in your cloud storage that looks something like this:

```custom
{set:My Set List}
Erica
It All Depends On Me
The Landlord
# You can add comments like this.
Left Handed Men
Sometimes===Erasure
Backless Number###Acoustic
… etc
```

Once it has been downloaded, BeatPrompter will recognize this as a set list file (because of the
`{set}` tag) and will add it to the filter combo box on the main song list view, with a “list” icon
to differentiate it from tag sets. ⚠️ **Note that the titles of the songs in the set list must
EXACTLY match the titles of the songs in your song collection**, otherwise BeatPrompter will display
a warning when you open the set list, displaying the names of the unknown songs.

If your collection of songs contains multiple songs with the same title, you can disambiguate the
set list entry by adding the artist, as shown in the example above. Use `===` (triple equals) as a
delimiter.

If you want to use a specific non-default variation in a set list, you can similarly denote the
variation name after the song name using a `###` delimiter (also shown above).

### Refreshing Set List File Content

Once BeatPrompter has loaded your set list file from cloud storage, you can force a refresh of the
file contents in a similar way to how you force a refresh of song files. Simply open the set list
from the filter combo box on the main song list view, and long-press any of the songs in the set
list. As well as options to refresh the song you have selected, you will see an additional option to
refresh the set list.

### Auto-Progression

By default, BeatPrompter will automatically move to the next song in the set once the current song
has finished. To play through a set list from any point, just start the song that you want to start
playing from. If you always want BeatPrompter to return to the song list after a song is completed,
change the value of the “Automatically Play Next Song” preference accordingly.

### Skipping The Current Song

If you have enabled BeatPrompter to progress through sets automatically, there will be an additional
section on the title screen of each song, showing you what song is coming next. You can instantly
skip the current song by clicking on this section.

### Temporary Setlist

You can compile a temporary set list by long-pressing on songs and choosing “Add to temporary set
list”. The set list called “Temporary” will then appear in the dropdown list. A long-press on any of
the songs in the Temporary set list will give you the option to clear the temporary setlist.

## Ultimate Guitar

In the filters list, you will find a filter for content
from [Ultimate Guitar](https://www.ultimate-guitar.com).
This will show as an empty list until you search for something, at which point, it will pull back
search results from the Ultimate Guitar website.

> Only the first page of search results from UG is displayed.

You can then select any of those search results to load the lyrics and chords directly from the
UG website.

> This functionality is **hugely** dependent on the Ultimate Guitar third-party provider.
> BeatPrompter
> is not affiliated with Ultimate Guitar, and has no control over the workings of the Ultimate
> Guitar website. If the creators of the Ultimate Guitar website change how their website operates
> under the
> hood, then this functionality will probably stop working until BeatPrompter is adapted to use
> those changes. Put simply, **do not rely on this functionality for your performances**.

A long-press on an Ultimate Guitar song will offer you the option to copy the song content to the
clipboard in ChordPro format.

There are several limitations to the content that Ultimate Guitar provides:

1) Songs from UG don't contain any timing information, so you can only display the songs in
	 manual mode.
2) Ultimate Guitar does not use the ChordPro format, so there is no particularly strict
	 definition of what a song should look like. To display them in BeatPrompter, the content is first
	 automatically converted to ChordPro. However, random comments, section indicators, etc, will
	 probably appear on your screen as part of the song. If this bothers you, copy the content from
	 UG and create your own nice-looking ChordPro version.

## Version History

See the [separate version history document](./HISTORY.md).

## Donate

I have put a lot of work into this largely-misunderstood app. If you’re one of those special people
who “get it”, maybe buy me a drink for my efforts? I am happy to accept any donations via:

<a href="https://www.paypal.com/donate/?hosted_button_id=4YW4C6YH3YE9J" target="_blank"><img src="../media/paypal.png" alt="Donate via PayPal" style="height: 60px !important;width: 217px !important;" ></a>
<a href="https://www.buymeacoffee.com/peeveen" target="_blank"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" style="height: 60px !important;width: 217px !important;" ></a>
<a href='https://ko-fi.com/G2G817J2JM' target='_blank'><img height='60' style='border:0px;height:60px;' src='https://storage.ko-fi.com/cdn/kofi6.png?v=6' border='0' alt='Buy Me a Coffee at ko-fi.com' /></a>

Thanks!

## Bug Reports & Suggestions

I hope you like BeatPrompter, but if there’s anything you think is missing, or could be improved,
please let me know via [email](mailto:steven.fullhouse@gmail.com).

If you find any bugs, please email me the song file that you are using so that I can test it, along
with the minimum and maximum font size values you are using, and the make & model of device that is
running the app.

I created BeatPrompter for my own use in live performances. I “eat my own dog food”, as the
marketing people like to say, so I really don’t want it to fail.

I am an ignorant Brit, so the translations for the various languages were done using Google
Translate and Gemini. If there is anything unpleasant in there, then I blame Google.

BeatPrompter was created with Android Studio, and was tested, and confirmed as working, with the
following devices:

- Huawei P10 Plus (Oreo)
- Samsung Galaxy S9 (Oreo)
- Acer Iconia One (KitKat)
- Redmi Note 13 (Android 14)

Bluetooth pedal functionality was tested with an AirTurn PED BlueTooth pedal (various modes tested).
It has also been seen working with a Donner page turner.

So far, MIDI functionality has been tested with the following devices and software utilities:

- Pigtronix Infinity Looper
- BOSS RC-10R
- BOSS OD-200
- TC-Helicon VoiceLive 3 Extreme
- Line6 Helix Floor
- MIDI-OX (Windows PC)
- `sendmidi.exe` (Windows PC)
- FL Studio (Windows PC)

## Known Bugs

- If a song contains a `{pause}`, MIDI song position pointer messages can produce out-of-sync
	results. Mixing these two features is not really advised.
- No version checking in Bluetooth communication messages. If you attempt to synchronize different
	versions of the app via Bluetooth, expect crashes. Just make sure everyone is using the latest (or
	at least, the same) version.
- Metronome functionality in mixed-mode songs has not yet been properly implemented.

## Troubleshooting

- If you have problems using any of the cloud services, try deleting all cached data pertaining to
	the particular cloud app using your Android application manager settings.
- If your files are downloading but not appearing in the song list, make sure there is at least a
	`{title:Blah}` or `{t:Blah}` tag in the song file. Any text file that is downloaded that does *
	*not** have a title declared **within** it is assumed **not** to be a song file, and will not be
	treated as one.

## Acknowledgements

Thanks to my wife Jules for putting up with me spending hours writing this.

And thanks to these power-users for their dogged vigilance, excellent feature requests, and coffee
support. Without their input, this app would have half as much functionality and twice as many bugs.

- Matt Carr
- Jörg Goertz
- Roger Leonhardt
