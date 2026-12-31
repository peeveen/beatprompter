# BeatPrompter MIDI Documentation

## MIDI Settings

These are the settings pertaining to MIDI functionality that you can change via the “Settings ...”
menu.

| Setting                             | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
|-------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Connection Type                     | Tell the app what type of MIDI connection you want to use:<br/><br/>**USB On-The-Go**: This will send MIDI signals via the USB socket on your phone. You will probably need a USB OTG adapter connected to some kind of MIDI cable to use this. This is the only option that will work for pre-Android-6.0 devices. If you have a relatively modern device, you will probably not need this, and should not enable it.<br/>**Native (recommended)**: Android 6.0 introduced native MIDI support, without the need for an intermediary adapter.<br/>**Bluetooth**: Use Bluetooth MIDI to communicate.<br/><br/>Changing this setting will reset all existing connections.            |
| Active incoming MIDI channels       | This allows you to specify what MIDI channels BeatPrompter will listen to. Messages received on unselected channels are immediately ignored.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| Active outgoing MIDI channels       | This allows you to specify what MIDI channels BeatPrompter will send data to. Messages intended for unselected channels will not be sent.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| Default Output MIDI channel         | BeatPrompter can send messages to any MIDI channel, but when a particular channel is not specified by a MIDI message tag, this will be the channel that BeatPrompter uses.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| Send MIDI clock signals             | If a song has beat timings encoded in it, then BeatPrompter can output MIDI start/stop/clock timing signals at the appropriate rate so that you can control external MIDI devices. You can enable/disable this functionality using this preference. Individual songs can override this preference using the `{send_midi_clock}` tag within their files. See the `{send_midi_clock}` tag documentation later for more details.                                                                                                                                                                                                                                                       |
| Initial MIDI messages event         | Defines when any initial MIDI messages that a song contains (i.e. those declared before the first line) will be sent. You can choose to have the events sent at the song title screen, or after the song title screen.                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| Start/stop/continue on MIDI signals | If a MIDI input is connected to the app, then any MIDI start/stop/continue signals that it receives will cause the song to start/stop/continue.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| Output MIDI Trigger                 | If a song contains a MIDI trigger (either a ProgramChange or SongSelect message that instructs BeatPrompter to automatically load that song), then it can optionally send that message back out once it has loaded. The value of this setting will determine whether that happens:<br/><br/>**Always** = trigger message is sent out<br/>**Never** = trigger message is not sent out<br/>**When Started Manually** = trigger message will be sent only if the song was started manually, i.e. not by an incoming MIDI message.<br/><br/>Note that if the MIDI trigger data contained in the song has wildcards in it, it will not be sent, regardless of the value of this setting. |
| Trigger safety catch                | BeatPrompter is always listening to the MIDI messages that are coming in. This setting controls whether the app should obey a MIDI trigger if a song is already loaded. The available options are:<br/><br/>• Never<br/>• When at title screen<br/>• When at title screen, or paused<br/>• When at title screen, or paused, or on last line of song<br/>• Always                                                                                                                                                                                                                                                                                                                    |
| Show MIDI command confirmation      | Display a pop-up confirmation message when you execute a MIDI command from the “MIDI Commands” list (off by default).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| MIDI Controls                       | Map incoming MIDI Control Change (CC) messages (on active incoming MIDI channels) to the six song-display control actions (**Page Down**, **Page Up**, **Line Down**, **Line Up**, **Left**, **Right**) as well as a direct **Backing Track Volume** control (mapping CC values `0–127` directly to `0–100%` for expression pedals). Each control supports **MIDI Learn**, optional channel/value matching (including `Any`), and clearing.                                                                                                                                                                                                                                         |

## MIDI Trigger tags

These are the tags that can be added to song files to trigger their automatic loading when a
particular MIDI message is received.

| Tag                                                | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
|----------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `{midi_program_change_trigger:pc,msb,lsb,channel}` | If you insert this tag into a song file, then BeatPrompter can automatically load the song if it receives a matching MIDI signal. For the song to be loaded, it would need to receive two Control Change MIDI signals that match the `msb` and `lsb` values, followed by a Program Change signal that matches the value of `pc`. The “channel” value is optional, but if specified, it means that the song will only be loaded if the signals are received on that channel.<br/><br/>NOTE: A value of `*` can be used as a wildcard for any of these values.<br/><br/>Example: `{midi_program_change_trigger:16,0,112}`<br/><br/>This would load the song automatically if it receives two Control Change values of MSB=0 and LSB=112 followed by a Program Change value of 16. In this example, because no explicit channel number has been specified, these signals can be received on any of the channels that BeatPrompter is listening to. |
| `{midi_song_select_trigger:n}`                     | Very similar to the tag above, this one will automatically load the song if BeatPrompter receives a Song Select MIDI signal with the given value. Song Select messages are broadcast across all channels, so there is no need to specify a channel with this tag.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |

> For non-channel values, you can also use (e.g.) `<64`, or `>=96` to specify that a trigger should
> activate if it receives a value greater/less-than (or equal to) a particular value.

## MIDI Message tags

The following tags instruct BeatPrompter to send out MIDI messages.

- If the tag is defined before the first line of lyrics or chords in a song file, then the MIDI
	message is sent as soon as the song is loaded.
- If the tag is defined on a line of lyrics or chords, then the MIDI message is sent as soon as that
	line begins.
- For any tag that contains a `channel` parameter, this parameter is optional, but if provided,
	should be in the format `#N`, where N is the channel number, so, for example `#10` or `#1`. If
	omitted, then the default output MIDI channel (as defined in the app settings) is used.
- Parameter values are, by default, interpreted as normal decimal values, unless the parameter
	starts with `0x`, or ends with `h`, or just “looks like” hexadecimal characters. For example, `30`
	would be interpreted as decimal, `0x30` or `30h` would be interpreted as hexadecimal, and `1E` or
	`3f` would be interpreted as hexadecimal.
- All values should be in the range 0-127.
- Channel values should be in the range 1-16.
- If you want to send a Program Change or Song Select message when the song is loaded, and also use
	the same values as a trigger, you only need to define the trigger tag and choose the relevant
	value for the “Output MIDI Trigger” preference (though this functionality will not work if the
	trigger contains wildcards).
- Although not listed below, all these tags can have an extra parameter: a timing offset. If you
	don’t want the MIDI message to be sent as soon as the line begins, you can offset it by a certain
	number of beats, or an exact number of milliseconds. To include this parameter, put it at the end
	of the tag, separated from the rest of the tag by a semicolon, e.g.
	`{midi_program_change:14,0,112;>>}` will make this message be sent two beats later than usual,
	whereas `{midi_continue;-750}` will make this message be sent 750 milliseconds before the
	line is reached. NOTE: If your offset moves the MIDI message to before the start of the song, you
	will be shown an error message on the song title screen. The maximum offset is 16 beats or 10
	seconds.

| Tag                                                   | Description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
|-------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `{send_midi_clock}` or `{send_midi_clock:true/false}` | This tag can be defined anywhere in the song file (omitting the value defaults to `true`). While playing songs that have beat timings encoded into them, BeatPrompter will output MIDI clock signals (0xF8) at the appropriate beats-per-minute rate, and will also output start (0xFA) and stop (0xFC) signals when the song starts or stops. It is possible to make use of these signals in a variety of ways. For example, if you have a looper pedal that can synchronize to beats, you can get an exact start/stop to your loop, snapped to the start and end of a bar, rather than having to gauge it manually. Or you could drive a drum machine, making it follow the speed of a song that changes speed throughout. Using `{send_midi_clock:true}` (or `{send_midi_clock}`) or `{send_midi_clock:false}` in a song overrides the value of the “Send MIDI Clock Signals” preference for that song (or variation). Also, see the [MIDI Beat Clock Signals](#midi-beat-clock-signals) section, later in this document. |
| `{midi_program_change:pc,msb,lsb,channel}`            | This tag will make BeatPrompter send up to three MIDI signals to listening devices; two “bank select” Control Change messages containing the `msb` and `lsb` values, followed by a Program Change message containing the `pc` value. Only the `pc` value is required for this tag, the rest are optional, and if omitted, will simply result in fewer Control Change messages being sent.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| `{midi_control_change:controller,value,channel}`      | This tag will make the app send out a MIDI Control Change message, containing the given values.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| `{midi_song_select:n}`                                | This tag will make the app send out a MIDI Song Select message containing the specified value.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| `{midi_start}`                                        | This tag will make the app send out a MIDI Start signal to all listening devices.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `{midi_stop}`                                         | This tag will make the app send out a MIDI Stop signal to all listening devices.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| `{midi_continue}`                                     | This tag will make the app send out a MIDI Continue signal to all listening devices.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| `{midi_send:b1,b2,b3,channel}`                        | This is a low-level MIDI command, and is included only for flexibility. It will make the app send a MIDI message of up to three bytes (`b2` and `b3` are optional parameters). If this is a message targeted at a specific channel, the lower nibble of `b1` will be replaced by the `channel` value.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |

## MIDI Aliases

If you make frequent use of MIDI commands in your song files, you can create a file of MIDI aliases
to save you having to remember the numeric values all the time.

1. In your cloud storage, create a text document of any name, with
	 `{midi_aliases:alias_set_name,active_by_default}`
	 as the first line (see below for meaning of the `active_by_default` argument).
2. In the following lines, create a tag `{midi_alias:alias_name}`, putting the name of your choice
	 in place of `alias_name` (alias names cannot end with `?`).
	- Alias names can contain `*` wildcards to match zero or more characters (e.g.
		`{midi_alias:SongName_*}` will match `{SongName_Live}`, `{SongName_Acoustic}`, etc.).
		Wildcard alias names must contain at least one non-`*` character and cannot be flagged as MIDI
		commands.
	- An exact alias match always takes precedence over any wildcard match (so you can define
		`{midi_alias:SongName_*}` for most variations alongside a specific override such as
		`{midi_alias:SongName_Acoustic}`). If no exact match exists and multiple wildcard aliases match,
		all matching wildcard aliases are resolved and all of their MIDI messages are sent.
3. On the next lines, enter some MIDI message tags as usual (the usual hashtag comments are also
	 allowed). You can parameterize your aliases using `?1`, `?2`, and `?3` to identify parameters.
	 Also, any hexadecimal values that contain an underscore character will have this replaced by the
	 optional channel parameter or the default output channel. See
	 the [Built-In MIDI Alias File](#built-in-midi-alias-file) section below for clarification.
4. The first blank line, end-of-file, or new `{midi_alias}` tag found after the current
	 `{midi_alias}` tag denotes the end of that alias.
5. Now, whenever you want to use that sequence of aliased MIDI messages in your song file, simply
	 put the tag `{alias_name}`. Obviously your alias name should not match any of the existing tags
	 that BeatPrompter recognises!
	- You can append `?` to the alias name (e.g. `{alias_name?}`, `{alias_name?:1,2}`, or
		`{[[symtitle]]_[[variation]]?}`) to mark the MIDI directive as **optional**: if no matching
		alias exists, it is silently ignored instead of reporting an unknown MIDI directive error.
6. An alias can refer to any alias defined **earlier** in the same file, but not to aliases defined
	 in other files.
7. Multiple aliases can have the same name with different numbers of parameters. The appropriate one
	 will be selected when they are executed.

### Activating and deactivating alias sets

The `active_by_default` argument in the `{midi_aliases}` tag can be `true` (which is the default
value if omitted) or `false`.

Any aliases in an alias set that is _inactive_ will effectively become no-op commands. This
means that any songs using them will _not_ generate "unknown MIDI command" errors, but the commands
will simply not do anything. This applies even if the alias set is used _indirectly_, e.g. as part
of a recursive alias from an active set.

You can activate or deactivate alias sets in a song file using the
`{activate_midi_aliases:alias_set_name_1,alias_set_name_2,...}` and
`{deactivate_midi_aliases:alias_set_name_1,alias_set_name_2,...}` tags. Both tags take any number
of comma-separated set names as a value, take effect from that point in the song onwards, and can
be used multiple times in a song file (for example, to temporarily disable a default-active set or
toggle sets across sections).

### Alias MIDI Channel

If you are writing aliases for a particular device that is listening on a particular channel, you
don't
need to put the specific channel value into every alias. Simply define the `{midi_channel:n}` tag in
your
alias file, and every MIDI tag after that will implicitly use the defined channel value.

### Example MIDI alias file

```custom
{midi_aliases:Guitar And Vocal Effects}

{midi_alias:distortion_on}
# This switches on the distortion in the guitar effects board.
{midi_control_change:16,127,#3}

{midi_alias:looper_on}
# This starts the vocal looper recording.
{midi_control_change:40,127,#4}
{midi_alias:looper_off}
# This ends the vocal looper recording and starts playback.
{midi_control_change:40,0,#4}
{midi_control_change:38,127,#4}
```

### Built-in MIDI alias file

This is the content of the built-in list of MIDI aliases, and is included here to demonstrate how
the parameterization of aliases works.

```custom
{midi_aliases:Default}

{midi_alias:midi_start}
{midi_send:0xFA}

{midi_alias:midi_continue}
{midi_send:0xFB}

{midi_alias:midi_stop}
{midi_send:0xFC}

{midi_alias:midi_song_select}
{midi_send:0xF3,?1}

{midi_alias:midi_control_change}
{midi_send:0xB_,?1,?2}

{midi_alias:midi_msb_bank_select}
{midi_control_change:0x00,?1}

{midi_alias:midi_lsb_bank_select}
{midi_control_change:0x20,?1}

{midi_alias:midi_program_change}
{midi_send:0xC_,?1}

{midi_alias:midi_program_change}
{midi_msb_bank_select:?2}
{midi_program_change:?1}

{midi_alias:midi_program_change}
{midi_msb_bank_select:?2}
{midi_lsb_bank_select:?3}
{midi_program_change:?1}
```

### Parameter expressions

Alias parameters are not limited to single MIDI bytes — song directives and nested alias calls can
pass arbitrary signed integers (decimal or hexadecimal, e.g. `160`, `300`, `0x3FFF`, `3FFFh`), and
any alias argument containing a parameter reference (`?1`, `?2`, …) can use integer arithmetic and
bitwise expressions to compute the resulting MIDI bytes.

For example, to set tempo on a device that expects a 14-bit value offset from 50 BPM split across
two Control Change messages:

```custom
{midi_alias:set_tempo}
# Set tempo MSB (0 = 50–177, 1 = 178–300)
{midi_control_change:30,(?1 - 50) >> 7}
# Set tempo LSB within the defined MSB range
{midi_control_change:31,(?1 - 50) & 7Fh}
```

A song file can then simply use `{set_tempo:160}` (or `{set_tempo:300}`).

Supported operators (in standard precedence order, highest to lowest):

| Precedence | Operators     | Description                                |
|------------|---------------|--------------------------------------------|
| 1          | `( ... )`     | Grouping                                   |
| 2          | `-`, `+`, `~` | Unary minus, unary plus, bitwise NOT       |
| 3          | `*`, `/`, `%` | Multiplication, integer division, modulo   |
| 4          | `+`, `-`      | Addition, subtraction                      |
| 5          | `<<`, `>>`    | Bitwise shift left, arithmetic shift right |
| 6          | `&`           | Bitwise AND                                |
| 7          | `^`           | Bitwise XOR                                |
| 8          | `\|`          | Bitwise OR                                 |

- Literals inside expressions can be decimal (`50`, `300`) or hexadecimal (`0x7F`, `7Fh`).
- Expressions apply only to parameter arguments (those referencing `?1`, `?2`, …), not to channel
	specifiers (`#n`).
- If an expression divides by zero or produces a final MIDI byte outside its valid range (`0–127`
	for MIDI data bytes, `0–255` for status bytes), a parsing error is reported.

### MIDI Start/Stop/Continue commands

When a song is started/resumed/stopped, BeatPrompter will send a MIDI Start/Continue/Stop command.
If you add any of the following tags to an alias that does not use parameters, the commands defined
by the alias will also be sent at these times.

```custom
{with_midi_start}
{with_midi_continue}
{with_midi_stop}
```

### MIDI commands

The `{midi_alias:name}` tag accepts a second, optional display-name argument, e.g.:

`{midi_alias:MyExcellentAlias,This Is How It Appears In The List}`

This indicates whether the alias is to be included in the "MIDI Commands" filter. The default is
blank, but an alias _must_ also be parameterless to be considered as a MIDI command, so if you
provide a value for the display name on an alias that accept parameters, you will see an error.

MIDI commands will be shown in the main list under the "MIDI Commands" filter. You can then click
on these list items to send the MIDI commands. This is useful for triggering MIDI events manually,
such as changing lighting, BGM, whatever.

### MIDI command palettes

In addition to triggering MIDI commands from the "MIDI Commands" filter list, you can define **MIDI
command palettes** — full-screen boards of large, colored buttons that can be accessed by
swiping from the main song list.

To create one or more palettes, add a text file to your song folder containing
`{midi_command_palette:...}` headers, each followed by up to 16 `{button:...}` directives (a new
`{midi_command_palette:...}` directive starts a new board in the same file):

```custom
{midi_command_palette:Lighting, 1}
{button:lights_blackout, Blackout, #222222}
{button:lights_warm, Warm Wash, #E67E22}
{button:lights_strobe, #9B59B6}
{button:lights_reset}

{midi_command_palette:Stage FX, 2}
{button:fx_smoke, Smoke, #336699}
{button:fx_haze, Haze}
```

- `{midi_command_palette:name[,order]}`: Starts a new palette and sets its name shown in the title
	bar. An optional integer `order` parameter controls the order of palettes in the carousel (lowest
	numbers first). Palettes without an `order` appear after ordered palettes, sorted alphabetically
	by name.
- `{button:command_name[,label][,colour]}`: Adds a button to the current palette (up to 16
	buttons per palette, displayed in the order they are defined in the file):
	- `command_name` must match the name (or display name) of a parameterless MIDI alias.
	- If one optional parameter is provided, and it starts with `#`, it is treated as a hex color
		(e.g. `#RRGGBB` or `#AARRGGBB`) and the button uses the alias's default label; otherwise it is
		treated as a custom button label with the default button color.
	- If two optional parameters are provided, the first is the custom label (which may be left blank,
		e.g. `{button:lights_strobe,,#9B59B6}`) and the second is the color.

Tapping a palette button executes the MIDI command in the same way as tapping it in the "MIDI
Commands" filter. Long-pressing a palette button opens the palette options menu (force refresh,
show errors, or edit). Pressing Back on a palette returns to the song list. All loaded palette
files are also listed under the **Command Palettes** filter, where you can jump directly to a
palette, inspect any parsing errors, or long-press for the same options.

### Triggering MIDI commands via incoming Control Change messages

You can configure a parameterless MIDI alias to be triggered when BeatPrompter receives a
specific Control Change message. Just add the
`{midi_control_change_trigger:controller,value,channel}`
tag to your alias definition. Just like the `midi_program_change_trigger` tag (documented above),
the `channel` argument is optional, and you can use wildcards (`*`) and greater-than/less-than
ranges.

> ⚠ You should not use a value of 0 or 32 for the `controller` argument, as these are reserved for
> MSB/LSB Program Change bank select messages. Incoming bank select messages will _never_ trigger
> any commands.

### Triggering MIDI commands when _any_ song is loaded

If you add a `{midi_init}` tag to any parameterless MIDI alias, that MIDI command will be sent
as soon as a song is loaded, and before any other MIDI commands specified in the song file.

If the order of all `{midi_init}`-enabled commands is important, you can add a numeric order value
(e.g. `{midi_init:5}`) and the commands will be executed in ascending numerical order. Directives
without this order value effectively have an order of zero.

The `{midi_init}` directive is useful if there are devices/settings that you want to deactivate at
the start of every song, in case an earlier song has left them in an active state.

### Specially-named MIDI commands

There are some MIDI command names that will be executed automatically at specific points during
the app lifecycle. If you define any commands with these names, they will be automatically
executed at the described time:

- `BeatPrompterSongList` will be executed when the song list is displayed (when the app first
	loads, or when a song ends).
- `BeatPrompterTitleScreen` will be executed when the title screen of any song is displayed.

## MIDI Beat Clock Signals

This is obviously a timing-critical feature. Due to the nature of the operating system, the
performance of this function can vary depending on how powerful your phone or tablet is, and what
other processes are running in the background.

The reliability of this feature has been found to vary from device to device. Investigations have
revealed that it is generally related to how frequently and how fast the JVM garbage collector runs
during song playback. This in turn can depend on how “wasteful” the underlying system libraries are
with regard to object allocation, particularly string allocation for logcat messages during screen
rendering, regardless of whether the string is logged or not.
