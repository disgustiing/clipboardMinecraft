# Chat Copy (clipboardMinecraft)

[Русская версия](README.md)

A client-side mod for Minecraft **1.7.10**. Copies chat to the Windows clipboard by selecting it with the mouse, the way ordinary applications do.

## Usage

- Hold **LMB** on a chat line and drag. The lines you select are highlighted in blue.
- Release: the selected lines are copied to the clipboard from top to bottom, whole lines.
- A single click on a line without dragging copies that line.
- After copying, a confirmation is shown for 1.5 seconds.

Works only while the chat is open. The mod is purely client-side and sends nothing to the server, so it can be used on any server, even one where the mod is not installed.

## How it works

The 1.7.10 chat geometry lives in `GuiNewChat.drawChat`: lines are drawn bottom-up from the point `(2, scaledHeight - 28)`, and the line height is `9 * chatScale`. The full line list is kept in `field_146253_i` (opened through an access transformer), index `0` being the newest line, and visible lines start at `field_146250_j` (scroll).

A client tick handler polls the mouse state, resolves the line under the cursor to an absolute index and accumulates the selection range. Highlighting and the confirmation are drawn by a `RenderGameOverlayEvent` handler.

The class has to be `public`, otherwise everything fails on the first event. FML generates the event handler in its own package, and a `package-private` class is not accessible to it (`IllegalAccessError`).

## Structure

| File | Role |
| --- | --- |
| `ChatCopy.java` | `@Mod`, registers the handler on the client only |
| `ChatSelectHandler.java` | all the logic: mouse polling, selection, clipboard, drawing |
| `META-INF/chatcopy_at.cfg` | access transformer: `field_146253_i` (chat lines), `field_146250_j` (scroll) |

## Building

GTNH build (ExampleMod) for Minecraft 1.7.10 and Forge 10.13.4.1614.

```bash
./gradlew build          # Windows: gradlew.bat build
```

The jar lands in `build/libs/` and goes into the client's `mods/` folder. JDK 8 required.
