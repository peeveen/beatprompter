# Version History

Versions prior to 1.70 are not listed.

## 1.85

- Bug fixes:
	- Fix for filter dropdown sorting bug.
	- Fix for preferences appearing behind the section header on some devices.
	- Fixed incorrect line numbers in error messages.
	- Various mixed-mode fixes:
		- Fix for bug where `{scrollbeat}` was offset after a `{beatstart}`/`{beatstop}` section.
		- Fix for bug where `{beatstart}` section didn't work unless a `{variation}` or `{audio}` tag
			was defined beforehand.
		- Fix for bug where `{beatstart}`/`{beatstop}` did not take effect unless song content was
			defined on the same line.
		- Fix for bug where scrollbeat indicator was temporarily missing when using `{beatstart}`/
			`{beatstop}`.
		- Fix for bug where scrolling or tapping in a trailing manual section after `{beatstop}` caused
			the beat indicator to reappear, the display to jump back, or audio to restart.
	- (Hopeful) fix for crash when you attempt to navigate away from a song *just* as it ends.
- Some variation modifications:
	- If a variation filter is selected, the default variation that plays will be the first variation
		defined in the song file that is currently selected in the filter.
	- The scrolling mode options in the "Play Song" dialog will now change depending on the selected
		variation.
	- Icons in the song list will now vary depending on what variations are selected in the filter,
		and what the default variation is.
	- Improved variation icon.
- Bluetooth device names that appear in UI will now use the user-defined alias name (if available).
- Added "send initial MIDI messages event" preference.
	- You can now make the app send any initial MIDI messages *at* the title screen or *after* the
		title screen.
- You can now define specially-named MIDI commands that will be executed when the song list or
	title screen is displayed.
	- For example, you might want to declare MIDI commands that reset any vocal or instrument effects,
		so you can talk to your audience in a "normal" voice.
- You can now specify `{audio:none}` for variations where there is no audio involved, rather than
	be forced to use a silent audio file.
- Smooth mode is now _always_ an option in the song play dialog.
	- You can choose the amount of time, with limits of 1 minute and 30 minutes.
- **POTENTIAL BREAKING CHANGE**: Song files can now use `[[...]]` as placeholders, which are
	replaced when the song is loaded.
	- The `title` and `symtitle` placeholders are implicitly available (allowing tags like
		`{audio:[[symtitle]].wav}`). By default, `symtitle` ("symbolic title") is the song title with
		all whitespace and invalid filename characters removed, and can be overridden with
		`{var:symtitle,...}`.
	- `[[variation]]` is replaced by the current variation name (cannot be used to define variation
		names in `{variations}` or implicit `{audio}` tags).
	- Ad-hoc variables can also be defined using `{var:name,value}` (synonym `{variable:name,value}`)
		and substituted via `[[name]]` or `[[name?]]`.
	- Variable names must start with a letter and cannot end with `?`.
- Added guitar tablature support with `{start_of_tab}` / `{sot}` and `{end_of_tab}` / `{eot}` tags.
	- Supports `{sot:static}` (default, static staff) and `{sot:animated}` (animated fretboard
		sequence loop).
	- Animated mode supports an optional step delay parameter in milliseconds (e.g.
		`{sot:animated, 300}`), which loops after `delay * 2` milliseconds.
	- All timing information for a tab section must be specified on the `{start_of_tab}` line; placing
		timing tags or commas on `{end_of_tab}` raises a parser error.
	- No other visible content (chords, lyrics, etc) can exist on the lines that define the tab.
		Adding any such content will generate a parser error.
- Introduced song fragment files and `{include:fragment_name}` tag.
	- Support for parameterized fragments (e.g. `{include:fragment_name, param1, param2}`) with
		positional placeholders `[[%1]]`, `[[%2]]`.
	- Fragment names and positional placeholders ending with `?` (e.g. `{include:fragment?}`,
		`[[%1?]]`) are optional and default to empty/ignored if unsupplied/missing.
	- If a fragment file named `Global` exists, its contents/variables are automatically included
		at the beginning of every song file via an implicit `{include:Global?}`.
	- Added a "Fragments" entry to the filter dropdown list (between set lists and MIDI aliases) to
		view cached fragment files, with long-press options to force-refresh or edit them in the cloud.
	- "Force refresh (including dependencies)" now refetches included song fragment files as
		dependencies.
- Added new `{audiolatency:nnn}` tag, allowing you to override the default audio latency in the song
	file.
	- Probably most useful on a per-variation basis, for situations where certain variations
		involve equipment that introduces more/less audio latency than others.
- Audio filenames in `{audio}` tags and image filenames in `{image}` tags can now end with `?` to
	mark them as optional (e.g. `{audio:track.mp3?}`, `{image:chart.png?}`).
	- If an optional file is missing, no error is generated.
- Variation names in `{varstart}`/`{varxstart}` tags can now end with `?` (e.g.
	`{varstart:Acoustic?}`) to mark them as optional.
	- If the named variation does not exist in the song, no error is generated
		and the section is safely ignored or included. Variation names defined in `{variations}` tags
		cannot end with `?`.
	- Any `{audio}` or `{image}` tag within an optional variation section is automatically treated
		as optional.
- Sometimes a `{beatstart}` section is only onscreen by a few pixels, making it hard to spot, so the
	scroll indicator bar now also pulses with the beatstart section highlight color when a
	beatstart section is visible on screen in Manual mode.
- Added more translations, and ran an AI agent over the existing translations.
- Songs played from Ultimate Guitar filter will now _always_ show capo information, regardless of
	preference setting.
- Added `{with_midi_device:...}` / `{end_with_midi_device}` and `{without_midi_device:...}` /
	`{end_without_midi_device}` song tags (plus no-underscore synonyms) to include or exclude
	sections based on which MIDI devices are connected when the song is loaded.
	- Supports comma-separated device names (case-insensitively), matching either a device's
		hardware/system name or its user-defined alias name from Android settings.
	- Device connection status is checked only when the song is loaded/initialized; connecting or
		disconnecting a device afterwards does not affect the loaded song.
- Added a `{deactivate_midi_aliases:...}` tag, as a complement to `{activate_midi_aliases:...}`.
	These tags can now be used multiple times in the same song.
- Added `{userstart}`/`{userend}` tags (plus `x` equivalents, and synonyms) for defining
	conditional sections that apply based on your configured user name.
	- "Custom Comments User" preference has been renamed to "User Name".
	- The value you define for the "User Name" preference automatically becomes a `[[user]]`
		variable.
- Added optional MIDI directive support by appending `?` to the directive name (e.g.
	`{[[symtitle]]_[[variation]]?}` or `{my_alias?:1,2}`), which silently skips the directive if no
	matching alias is defined. MIDI alias names defined with `{midi_alias:...}` can no longer end
	with `?`.
- **BREAKING CHANGE**: Conditional section tags (`{varstart}`/`{varend}`, `{varxstart}`/`{varxend}`,
	`{with_midi_device}`/`{end_with_midi_device}`, `{without_midi_device}`/
	`{end_without_midi_device}`, `{userstart}`/`{userend}`, `{userxstart}`/`{userxend}` and all
	synonyms), as well as `{variations}`, `{include}`, and `{end_of_tab}`/`{eot}`, must now appear on
	their own lines with no other text, chords, or tags. Single-line conditional sections and inline
	`{include}` tags will now report a parsing error.
- **BREAKING CHANGE**: `{image}` tags will now report a parsing error if any other visible content
	(lyrics, chords, or another visual tag) appears on the same line (timing and metadata tags are
	still allowed).
- Added "auto-sync" functionality.
- Added a "Use display cutout area" song display preference (off by default) to extend the song
	display into the camera cutout / notch area and use the full screen.
- Cloud storage modifications:
	- Migrated from deprecated OneDrive SDK to Microsoft Graph SDK.
	- Migrated to latest Google Drive authentication system.
	- Fixed Dropbox authentication error.
- The MIDI command "sent" confirmation popup will no longer appear by default. It can be re-enabled
	via a new preference.
- Can now configure MIDI clock for manual-mode song performance via "Play Song" dialog.
- Added `{sb}` synonym for the `{scrollbeat}` tag.
- **BREAKING CHANGE**: MIDI alias names defined with `{midi_alias:...}` can now include `*`
	wildcards (e.g. `{midi_alias:SongName_*}`), with exact matches taking precedence and multiple
	matching wildcards all sending their MIDI messages.
- MIDI aliases can now apply expressions to parameters, e.g. `(?1 - 50) >> 7`.
- Added MIDI command palettes.
- `{tag:...}` tags are now tracked per variation, and tag/variation filters in the dropdown cycle
	through include (✓), exclude (✕), and off (italicizing the dropdown title while active), showing
	songs with at least one eligible variation and automatically resolving short-taps to an eligible
	variation.
- Can now map incoming MIDI CC messages to functionality that previously only supported keyboard.
- Added GitHub as a cloud storage system.
- Added drum machine functionality.
- Now targets Android SDK 37 (hopefully no ill-effects)

## 1.84

- Another `{scrollbeat}` vs `{pause}` fix.

## 1.83

- Now targets Android SDK 36 (hopefully no ill-effects)
- Cloud path and Dropbox token preferences are now cleared whenever you select a different cloud
	storage system
- Fixed authentication bug, most noticeable in Dropbox.

## 1.82

- Screen now stays on during file sync (some devices drop wifi connection when screen goes off)

## 1.81

- Added variations to the filter list (and a preference to include/exclude them)
- Fixed variation/audio tag problem in database file
- Added "implicit icon from tag" functionality.

## 1.80

- Added `midi_init` tag.
- Performing a "force refresh" on a song/file will no longer jump to the top of the list after
	the operation completes.
- Fixed `{pause}` with large values (would sometimes cause slow performance, or out-of-memory
	crashes).
- Fixed "force refresh with dependencies" option.

## 1.79

- Fixed set list bug where titles with apostrophes in them would sometimes not match correctly.

## 1.78

- Added Ultimate Guitar chord/lyrics filter.
- Added optional `active_by_default` true/false argument to the `{midi_aliases}` tag, allowing
	for sets of MIDI aliases to be inactive by default, but activated on a per-song (or per-variation)
	basis using a new `{activate_midi_aliases:set_name}` song tag.
- Added new "MIDI command" filter. Parameterless MIDI aliases will be listed under this filter, and
	can be executed directly from the main list by tapping on it. However, only parameterless MIDI
	aliases that have been given a display name (via the newly-expanded `{midi_alias}` tag) will be
	listed here.
- Added new `{capo:n}` tag, allowing the key of the song to be derived more accurately.
	- Also added corresponding "Show capo setting on title screen" preference.
- No longer notifies you of each device disconnection twice (this was happening because, for most
	devices, there is an output and an input virtual device, and they are treated separately). Any
	identical connection/disconnection notification messages that are received within one second of
	each other are now ignored.
- Fixed tag filtering from the "All Songs" playlist. Songs marked as "filter only" were not being
	selected when a tag filter was chosen.
- MIDI commands can now be triggered by incoming Control Change MIDI messages using the new
	`{midi_control_change_trigger:controller,value,channel}` tag.
- MIDI triggers can now specify a greater/less-than (or equal to) comparison value that the trigger
	should activate on.
- MIDI parsing errors no longer appear as white-against-white in dark mode.
- The "Shuffle" menu option is now disabled when viewing lists of non-song items.
- Music icon in song list was not appearing correctly for some song/variation configurations.

## 1.77

- You can now jump to an upcoming on-screen `{beatstart}` section by tapping the screen, just like
	starting a song (previously, this was only possible with a pedal or Bluetooth keyboard).
- No longer replaces accidentals in unrecognized chords.
- Added preferences for trimming trailing punctuation, or using Unicode ellipses.
- Added preference for defining the height of the beat counter, as a percentage of the portrait-mode
	screen height.
- Added `{midi_channel:n}` tag for defining the channel that MIDI aliases use in one place, rather
	than on every MIDI command.
- Added song tags for `{year}` and `{icon}`, both sortable and displayable.
	- The `{year:nnnn}` tag allows you to specify the year that a song was released.
	- The `{icon:filename}` tag allows you to specify the filename of an icon image that should be
		shown in a user-defined position (left/right/etc) in the list. The icon images must be present
		in your cache of files.
- Removed the “Show song title” preference in favour of a new “Beat counter text overlay”
	preference. In this preference, you can choose what text to display over the top of the beat
	counter. Options are “Nothing” (default), “Song Title”, or “Current Time”. **If you have
	previously used the “show song title” preference, you will need to reconfigure this setting.**
- You can now launch a text editor directly from the long-press menu. Only available for cloud
	storage systems that have built-in editing facilities (currently only Google Drive).
- Updated launcher icon.
- Moved all documentation to GitHub.
- Improvements to file handling and synchronization:
	- The song database update operation is now more atomic, so there is less chance of data
		corruption if the app closes during an update.
	- Even if the song database is corrupted, the synchronization operation will now check for
		existing files left behind in app storage that match checksums of remote files, and will use
		them (without downloading again) if found.
	- Added a “stop” button to the synchronization dialog. If pressed, the database will be updated
		with everything that has been downloaded so far (so if you have a huge amount of files, you
		can
		now download chunks incrementally).
	- Google Drive sync now ignores shortcut links to files that no longer exist.

## 1.75

- More variation support
	- Added “Preferred Variation” preference
	- Added variation support to set lists
	- If a `{varstart}` or `{varxstart}` tag contains any variation names that were not defined in
		the
		`{variations}` tag, an error will now be shown when the song is loaded.
- Added `{no_chords}` tag
- Fixed rendering of `{pause}` progress bar
- Improved scrollbeat indicator position calculation
- Improved chord parsing
- USB device connection/disconnection message now shows device name.
- Audio tags can now define an absolute volume, not relative to default volume preference.
- Fixed inexact ExoPlayer volume setting.
- The color of comments can now be defined on a per-comment basis. **Also, be aware that the
	background color of in-song comments has been changed to match the screen background color.**
- When visible, the volume indicator and manual-mode “end song” messages are now positioned at the
	foot of the display, rather than the middle.
- Fixed the somewhat-neglected smooth-scrolling mode.

## 1.74

- Multiple tag filters can now be selected, applying on top of whatever the currently-selected
	“main” filter (e.g. folder, setlist, etc) is. So, for example, you can now choose a folder, and
	then show the songs that are tagged with “80s” or “90s” within that folder. Selecting a new “main”
	filter will, by default, clear the selected tag filters (configurable via preferences).
- Fixed `{beatstart}` bug
- Fixed bug when using {pause} with irregular `{scrollbeat}`
- Fixed page-down indicator color.
- No longer restarts when a Bluetooth keyboard (e.g. page-turner pedal) is connected or
	disconnected.
- Added song variations feature, and variation inclusion/exclusion sections (new “variations”,
	“varstart/varxstart”, and “varstop/varxstop” tags in documentation). Slight redesign of “Play
	Song” dialog as a consequence.
	- **BREAKING CHANGE:** In existing song files, if multiple `{audio}` tags are used to define
		alternative audio files that can be played, those tags must all now be on the same line. Audio
		files are now implicitly associated with variations.
- Added dark mode option (only affects song list, settings, and suchlike ... colors used by the song
	display screen are still determined entirely by preferences).
- Now shows a progress dialog while performing the first-time read of the database (instead of a
	blank screen), and won’t re-read the database every time you navigate away then back to the app.
- Greatly improved startup time (especially noticeable when you have hundreds of songs, audio files,
	etc). First launch of this new version will cache more information about your files. Subsequent
	launches will use that cached information.
- Changed BuyMeACoffee link on the About dialog from a text link to a nicer-looking icon, which will
	obviously be far more tempting to click!
- Added audio latency setting. This is also a new data item that is included in the Bluetooth
	message that band leaders send, so if you are using this version, ensure all band members are
	using it too, otherwise there will (probably) be communication errors.
- First-draft implementation of Bluetooth MIDI (with new Bluetooth MIDI Devices preference, allowing
	you to choose which paired devices to send MIDI messages to).
- The MIDI Connection Type setting is now multi-value. You can select multiple connection types if
	you are using them. **This is effectively a new preference that you may have to configure again if
	you are using MIDI.** However, the default value is “all connection types”, so you should not see
	any strange behavior unless you are physically connecting to MIDI-compatible devices but
	deliberately not using them.
- Fixed OneDrive “getting root folder” problem.
- Preferences will now persist between install/uninstall (dependent on periodic Google cloud backup,
	device-dependent).
- When files are being synchronized, failed downloads will now be retried up to a maximum of three
	times before the entire operation fails. This helps in situations where you experience momentary
	WiFi dropout, or random cloud API errors.
- If a “.filter_only” file is found in the root synchronization folder, it is ignored.
- Refreshing a file while a filter is selected will no longer jump back to the “All Songs” filter.
- The file synchronization will now take notice of renamed supporting files (audio/image/etc).
- Added new `{with_midi_start/continue/stop}` tags.
- Various MIDI fixes:
	- Fixed bug where MIDI tags on the same line as a `{beatstart}` tag would be ignored.
	- Fixed USB MIDI bug where some messages were not being padded to four bytes.
	- Fixed MIDI alias overloading.
	- Native MIDI receiver thread now stops correctly after device disconnection, allowing
		successful
		reconnection.
- Added new chord features
	- `{transpose}` and `{chord_map}` tags
	- Transpose option on long-press play dialog. This is also a new data item that is included in
		the
		Bluetooth message that band leaders send, so if you are using this version, ensure all band
		members are using it too, otherwise there will (probably) be communication errors.
	- New chord display preferences (“Always Use Sharps” and “Display Unicode Accidentals”)

## 1.71

- Fixed MIDI
- **Potential breaking change**: Any MIDI tags on the first line of the song will now be sent when
	the song starts, rather than when it is loaded.

## 1.70

- Housekeeping: all deprecated `AsyncTask`s replaced by Kotlin coroutines.
- Added interim progress dialog to cloud folder selection UI, as OneDrive can take a while to obtain
	the root path.
- Added new sortable `{rating}` tag, allowing you to order your song list with your favorites at the
	top.
- Last line in a beat-mode song is now highlighted correctly (if “Highlight Current Line” is
	enabled).
- Some small beat-calculation fixes:
	- Changed precedence of `{bpl}`, `{b}` and comma-shorthand tags (note that this is a **potential
		breaking change** if any of your song files have more than one of these tags on the same
		line).
		Commas take precedence, then `{b}`, then `{bpl}` (though, of course, `{bpl}` is a lasting
		change
		that affects any later lines).
	- Fixed buggy scroll indicator size change when `{bpb}` changes during scrollbeat changes.
