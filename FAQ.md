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

> Use a keybind you've assigned to Record Macro.
>
> Run `/du macro record [name] [gui] [includeMovement]`.

Omit the GUI or use `*` to start immediately. Quote a GUI title containing spaces,
for example `/du macro record my-macro "Large Chest" true`. The final argument
opts in to recording camera movement. Delete an existing macro before recording
another one with the same name.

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

Open a macro in **Macros** to edit its script. Use **Check** to validate the
draft without running it. **Run Draft** plays chat and wait actions without
saving. Click a diagnostic to jump to its line, or click an action in **Tips**
to insert an example. Recording and playback defaults are under **Macros → Defaults**.

### Macro timing

- `wait 20` waits 20 game ticks. At 20 ticks per second, that's about one second.
- `waitms 250` converts milliseconds to game ticks, rounding up to a minimum of one tick.
- `@250 chat "Hello"` sets the delay before that line to 250 ms in place of the
  default playback delay. On a `wait` or `waitms` line, the longer of the two
  delays is used; they're not added together.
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
