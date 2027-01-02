# Frequently Asked Questions 
If your question isn't answered here, feel free to create a ticket in our [Discord](https://discord.gg/dupes).

# Getting Started

## What version is this mod for?
This mod is for **Minecraft 26.2**.

## How do I install the mod? / How do I install Fabric?
Go to the [Fabric](https://fabricmc.net/) website and click Download to download the [Fabric Installer](https://fabricmc.net/use/installer/). Open the installer, then select:

> Minecraft Version: **26.2**
>
> Loader Version: **0.19.3**

Click Install. Once the installation is complete, you'll need to install [Fabric API](https://modrinth.com/mod/fabric-api/version/0.141.5+1.21.11), return to the Fabric website and click Download Fabric API. Download the version of Fabric API that matches Minecraft 26.2.

After downloading it, place the Fabric API .jar file into your .minecraft/mods folder. If you're unsure how to install mods, check out the [installation guide](https://docs.fabricmc.net/players/installing-mods) on the Fabric website.

Finally, place the [DupersUnited](https://github.com/DupersUnited/dupersunited-mod/releases/) mod .jar file into the same mods folder. You can then launch Minecraft using the Fabric installation, and the DupersUnited mod should load automatically.

# Features & Usage

## How do I select which packets to pause?
You have to open the ClickGUI, click on "Delay Packets", you can customize which packets listed get paused while you have delay packets on.

<img width="600" height="350" alt="DelayPackets" src="assets/delaypacketsconfig.gif" />

If you're confused, refer to the GIF above.

## How do I use Macros?
Macros lets you record actions you perform and play them back later.

### Recording a Macro

There are two ways to start recording a macro:

> Use the **Start Recording** keybind.
>
> Run `/du macro record [includeMovement]`.

Recording starts immediately with any GUI. Recordings use the first available
name in the series `recording-1`, `recording-2`, and so on. Use
`/du macro record true` to include camera movement.

Once recording starts, you'll be notified in-game. From there, you can perform any actions you want to include in the macro, such as:

> Clicking buttons or slots
>
> Delaying packets through the GUI
>
> Soft closing the GUI
>
> Running commands
>
> Sending chat messages

Everything you do while recording will be saved to the macro. (*saved in DupersUnited/macros/*)

<img width="600" height="350" alt="recordmacro" src="assets/recordmacrogui.gif" />


When you're finished, click **End Macro Recording** or run `/du macro finish`.
The command also cancels a recording that's still waiting for its target GUI.


### Using Macros

Once you've recorded a macro, you can run it in two ways, by running /du macro run (name) or by assigning the macro to a keybind and press the assigned key.

Macros are individual UTF-8 `.macro` files. Use **Open Folder** in Macro Manager
to find them, and **Reload** to pick up changes from another editor. Old JSON
macros are backed up as `.json.bak` once converted. Files can have a metadata
comment on the first line for their keybind and description.

Open a macro in **Macros** to edit its script. Filename tabs mark unsaved
changes. Use **Ctrl+O** to open another macro without losing your draft,
**Ctrl+Tab** to cycle open tabs, or **Ctrl+S** to save in place. The editor checks your script as
you type. Hover over a marked line to see its error. In-game, **Run** saves the
macro, closes the editor, and starts playback. Click an action in **Tips**
to insert an example.

Macro chat and commands use Minecraft's normal chat submission. For example,
`say "Hello"` sends chat, `say "/help"` runs a slash command, and `say ".help"`
lets Meteor handle the message if it is installed and configured to use `.`.

Use **Tab** to complete commands, wait providers, item IDs, or time units.
**F8** jumps to the next error; **Shift+F8** jumps to the previous one. The
editor numbers lines, matches braces, and indents blocks as you type. Search
**Macro Tips** for actions, expressions, and control flow. Playback errors
appear in chat with the macro name and line or step number.

### Conditional blocks

Use `if <boolean expression> {` to open a block, `} else {` for an optional
alternative, and `}` to close it. Put each action on its own line. Blocks can
be nested, and expressions are evaluated during playback.

```text
if held item is "minecraft:stick" {
    if not gui title is "Large Chest" {
        say "The chest isn't open."
    }
} else {
    say "I'm not holding a stick."
}
```

Boolean expressions include `true`, `false`, `held item is "<item-id>"`, and
`gui title is [not] "<title>"`. Prefix an expression with `not` to negate it.
`held item` returns the main-hand item ID, or blank when empty. Use
`held item is blank` to check for an empty hand. GUI titles are compared case-insensitively.

Use `and`, `or`, and parentheses to combine expressions (`not` binds first,
then `and`, then `or`). `wait until` uses the same expressions as `if`, with
an optional `within <duration>` timeout (600 ticks by default).

```text
wait until gui is closed within 5 seconds
set {roll} to random 1 to 6
repeat 3 times {
    if inventory contains "minecraft:stick" and (loop index is {roll} or amount of "minecraft:stick" in inventory is at least 2) {
        notify "Ready."
    } else {
        notify "Waiting for my turn."
    }
    wait 2 ticks
}
stop "Demo complete."
```

`gui is open` and `gui is closed` check whether any screen is open. Inventory
expressions count the hotbar and main inventory. `repeat` accepts 0–1000
iterations, and `loop index` starts at 1 for the innermost loop. `random` picks
an integer including both endpoints; `set` stores the result for the current
run. `notify` shows a local message, and `stop` ends the macro with an optional
local reason.

Inside a `repeat`, `break` exits the innermost loop and `continue` skips the
rest of its current iteration. Both work inside nested `if` blocks.

More expressions for `if` and `wait until`:

- `item in slot 13 is "minecraft:paper"` and `slot 13 is empty` inspect the
  current container. An unavailable slot matches neither expression.
- `gui title contains "Storage"` matches part of the title, ignoring case.
  `set {title} to gui title` stores the title as text (empty if no screen is open).
- `selected hotbar slot` is zero-based. `health` is measured in health points
  (two per heart), `hunger` in food points, and `is on ground` is a boolean.
- Use `{title} is set` to check whether a variable has been assigned.
  Numbers support `is at least`, `is at most`, `is greater than`, and `is less than`.
- `notify "Found %{count}% sticks in %gui title%."` inserts values only into
  local messages. Use `%%` for a literal percent sign.
- `server address` gives the current server's connection address (blank when
  unavailable); `dimension` gives its resource ID, such as `minecraft:overworld`.
  Use `is in singleplayer` or `is in multiplayer` to check the session type.

### Macro timing

- `halt` and `sleep` are aliases for a duration-based `wait`.
- Durations require an explicit unit. `wait 20 ticks` and
  `wait 20 minecraft ticks` both wait 20 game ticks.
- `wait 2 seconds` and `wait 2 minutes` use real elapsed time. You can use
  milliseconds (`ms`), seconds, minutes, hours, and days, including decimals.
- `wait 1 minecraft minute` and `wait 2 minecraft days` use the Minecraft
  day length of 24,000 game ticks. Fractional ticks round up; changing the
  world's time of day does not skip a wait.
- GUI and teleport timeouts use the same duration syntax. For example,
  `wait for gui "Large Chest" within 3 seconds`, `wait for gui-close within 1 minecraft hour`,
  or `wait for teleport within 5 seconds`. Older timeout clauses using `or`
  are converted when opened in the editor.
  Unspecified timeouts still default to 600 ticks.
- Recorded delays appear as standalone `wait` lines. The editor converts old
  delay prefixes automatically when opening a saved macro. Legacy `waitms 250`
  becomes `wait 5 ticks`. Use `wait 250 ms` for real time.
- Pausing playback freezes its timers. Stepping lets the current action finish,
  then pauses again. An explicit GUI or teleport wait that times out stops
  playback and reports its location. Leaving the world also stops playback.
- The macro HUD shows progress while running. Use **Stop** in the Macro Manager
  or `/du macro stop` to end playback early.

<img width="600" height="350" alt="runmacro" src="assets/runmacrogui.gif" />

## What is a proxy?
A proxy is a server that acts as an intermediary between your device and the internet. It routes your traffic while hiding your IP address.

### How do I use proxies in the mod?

We recommend you use [LiquidProxy](https://liquidproxy.net/) or [Webshare](https://www.webshare.io/), Both of these are **paid services**.

### How do I add a proxy?

On the main screen, click DupersUnited.

1. Open Proxy Manager.
2. Enter your proxy details.
3. Save the proxy.

Your proxy is now available to use in the mod.

### How do I link to a proxy?

On the main screen, click DupersUnited.

1. Open Accounts.
   <img width="1918" height="224" alt="accountscreen" src="assets/accountscreen.png" />

2. Click Proxy.
3. Select the proxy you want to assign to that account.

<img width="1919" height="168" alt="accountlinkproxy" src="main/assets/accountlinkproxy.png" />

# FAQ & Troubleshooting

## What do these errors mean?

### Outdated Fabric Loader

This error means your fabric loader version is **outdated**! You'll need to follow the steps above to download the latest fabric loader version.

<img width="778" height="220" alt="wrongloaderverfabric" src="assets/outdatedfabric.png" />

### Incorrect Minecraft Version

This error means you are **not** running the correct version of Minecraft. This mod requires **Minecraft 26.2**.

<img width="776" height="243" alt="incorrectmcvererror" src="assets/badmc.png" />

## Can I use this mod on my phone/with pojav?

No, we do not support pojav launcher and we **don't** plan on offering any support for it.

## Is this a RAT?

No, please feel free to go through our code as we're fully open source, make sure you are downloading the mods from the **official** source (this GitHub repository or our Discord server). If you have any questions about anything in our mods code feel free to open a ticket in our discord server under "Mod Support"
