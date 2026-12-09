# Master Ignition Helper

**Keyboard shortcuts and snippets for the Ignition Designer's script editor**, using the keys you
already know from popular web browsers and code editors.

```
Ctrl+Tab        next tab              Ctrl+T          quick open by name
Ctrl+1 … 9      jump to tab           Ctrl+Shift+O    go to function
Ctrl+W          close tab             Ctrl+Shift+↑/↓  previous / next function
Ctrl+Shift+T    reopen closed tab     F12             go to definition
Ctrl+D          add next occurrence   Alt+F12         peek definition
Ctrl+F2         all occurrences       Alt+Shift+↑/↓   copy line up / down
Ctrl+Shift+Del  delete line           word + Tab      snippet (tread, tryj, ...)
Ctrl+S          tabs/spaces check, then save
```

---

## Why

The Designer's script editor is fine for typing code, but it's slow to get around:

- **Switching scripts** means clicking a tab. Ctrl+PgUp/PgDn only work after you've clicked into
  the editor pane first.
- **Opening a script** means expanding folders in the Project Browser, or typing in its filter
  box and then double-clicking the result.
- **There's no way to jump between functions** in a long script library, and no outline of
  them.
- **Calling `project.utils.parseTag()` from another script** means hunting for `utils` in the
  Project Browser to see what `parseTag` does. There's no go to definition.
- **Renaming a variable** inside a function means changing every occurrence by hand, because
  there's only one cursor.
- **Mixed tabs and spaces** come in with every script pasted from somewhere else. At best
  Jython stops with an IndentationError; at worst it reads a line into a different block than
  the editor shows, because it counts a tab as 8 spaces.

Every modern code editor and IDE solved these years ago. This project
brings the same keys to the Designer.

Honestly, I'd rather this module didn't have to exist. My hope is that Inductive Automation
builds these keys into the Designer itself, so they ship by default and nobody has to install
anything.

## Three versions, same keys

| Version | Folder | Runs where | Install on the gateway? | Best for |
|---|---|---|---|---|
| **Designer module** | [`module/`](module/) | Inside the Designer (Java, Ignition SDK) | Yes, once; then every Designer that connects gets it | Teams, and anyone who can install modules. Most features |
| **AutoHotkey v2** | [`ahk-v2/`](ahk-v2/) | Next to the Designer, on your PC | **No** | When you can't or don't want to touch the gateway |
| **AutoHotkey v1.1** | [`ahk-v1/`](ahk-v1/) | Next to the Designer, on your PC | **No** | People still on AutoHotkey v1 |

Use **one** of them, not several (they use the same keys). The two AutoHotkey versions close
each other when started.

## Features

| Keys | What it does | Module | AHK v1/v2 |
|---|---|:-:|:-:|
| **Ctrl+Tab** / **Ctrl+Shift+Tab** | Next / previous editor tab, from anywhere in the Designer, then the cursor goes into the code | ✅ | ✅ |
| **Ctrl+PgDn** / **Ctrl+PgUp** | Same, without having to click into the editor first | ✅ | ✅ |
| **Ctrl+1 … Ctrl+8** | Jump straight to the 1st … 8th tab | ✅ | ✅ |
| **Ctrl+9** | Jump to the last tab | ✅ | ✅ |
| **Ctrl+T** | **Quick open.** Type part of a name, press Enter, and it's open with the cursor in the code. Type **`>`** first to list the current script's functions instead | ✅ fuzzy list of every project resource by name, plus `>` | ✅ through the Project Browser's filter box |
| **Ctrl+W** | Close the current tab (your changes stay in the project) | ✅ | — |
| **Ctrl+Shift+T** | Reopen the last closed tab, cursor where you left it. Press again for the one before (last 20) | ✅ | — |
| **Ctrl+Shift+Down** / **Up** | Cursor to the next / previous `def` or `class` | ✅ | ✅ |
| **Ctrl+Shift+O** | **Go to function**: a filterable list of the script's functions (`Outer.inner` for nested ones), Enter jumps | ✅ | ✅ |
| **Ctrl+F12** | Same list, for PCs where Ctrl+Shift+O is taken | ✅ | — |
| **F12** | **Go to definition** of the name under the cursor, e.g. `script_b.some_function` or `folder.script_b.fn`: opens that script with the cursor on the `def` (see below) | ✅ | — |
| **Alt+F12** | **Peek definition**: the function's code in a small window right under the line, without leaving your script | ✅ | — |
| **Ctrl+D** (or **Ctrl+Shift+D**) | **Add next occurrence**: select the word, then each press adds the next match as another cursor. Typing changes them all | ✅ | — |
| **Ctrl+F2** or **Ctrl+Shift+L** | **Select all occurrences** of the word or selection as cursors, then type to change them all | ✅ | — |
| **Alt+Shift+Down** / **Up** | **Copy line** (or the selected lines) below / above | ✅ | — |
| **Ctrl+Shift+Delete** | **Delete line** (or the selected lines) | ✅ | — |
| **word + Tab** | **Snippets:** a trigger word becomes a ready-made block; Tab / Shift+Tab move between the places to fill in | ✅ | — |
| **Ctrl+S** | **Tabs/spaces guard**, then the normal save (see below) | ✅ | ✅ |

### Changing the keys

**Tools > Master Ignition Helper > Keyboard Shortcuts...** lists every action with its keys:

- **Add key...**, then press the keys you want. Keys you type with (plain letters, Shift+letter)
  are refused. If another action has that key, it asks before moving it. Keys that normally mean
  something else, like Ctrl+C or Alt+letter, ask first too.
- **Remove key**, **Turn off**, **Default keys** for one action, or **All defaults**.
- **Save** applies the keys right away, no restart. They're kept for **you, on your PC**
  (`%USERPROFILE%\.ignition\master-ignition-helper\shortcuts.properties`, only the ones you
  changed), so everyone on the team can have their own.

### The Ctrl+S tabs/spaces guard

Before every save it checks all open scripts, including background tabs and the event script
you're typing in, for lines whose indentation contains spaces. If it finds any, it lists them and
asks:

- **Convert to tabs and save**, as one undo step (Ctrl+Z gets the spaces back).
- **Save as it is** (the default).
- **Cancel.**

It skips lines whose indentation Python ignores: continuation lines inside brackets or after
`\`, text inside `"""strings"""`, and blank or comment-only lines. It converts 4 spaces to a tab
(2 when the file is clearly indented in 2s). Leftover spaces that don't make up a whole tab stay
as they are.

If converting would move any line into another block (possible when a script mixes tabs and
spaces), it leaves that script as it is and lists the lines to fix by hand.

After converting, it checks that only the indentation changed. If anything else differs, it puts
the original text back and doesn't save.

The AutoHotkey versions only convert scripts up to 1023 characters, the most the Java Access
Bridge can write back. Longer scripts are listed to fix by hand.

### Quick open (Ctrl+T)

- **Module:** a popup listing every resource in the project by name: scripts first, then everything
  else (views, windows, named queries, ...) grouped by type, with each one's folder shown next to
  it. Type to filter by
  name: names that start with what you typed come first, then names that contain it, then fuzzy
  matches (`svval` finds `saveValues`). If the resource is already open, its tab comes to the
  front instead of opening twice.

  ![Ctrl+T: every resource in the project, scripts first, then named queries, reports and the rest, each with its folder and type](docs/images/quick-open.png)

  **Type `>` first** (or `@`) and the same popup lists the **functions of the current script**
  instead, with the one you're in preselected: `>pars` filters, Enter jumps.

  ![Ctrl+T then >: the functions of the current script with their line numbers, the one the cursor is in preselected](docs/images/quick-open-functions.png)
- **AutoHotkey:** the cursor jumps to the Project Browser's own Filter box. Type, then Enter
  opens the first match, Down picks another and Esc cancels. The filter is cleared afterwards.

### Go to and peek definition (F12, Alt+F12)

Put the cursor on a name and press **F12** to jump to where it's defined, or **Alt+F12** to see
it in a small read-only editor under the current line.

![Alt+F12 on script_1.execute_me(): the function's code opens in a small window right under the line, titled "script_1.execute_me, script_1, line 1"](docs/images/peek-definition.png)

It works for:

- Project Library calls by their full name: `script_b.some_function()`,
  `folder.script_b.some_function()`, or `folder.script_b` itself (opens the script).
- Names brought in with `import ... as` or `from ... import` at the top of the script.
- Functions, classes and top-level variables of the script you're in, including
  `self.method()`.

If the other script is open with unsaved changes, it uses those. Inside the peek, **Enter**
opens the script there, **F12** / **Alt+F12** follow another name from inside the peek,
**Backspace** goes back and **Esc** closes it.

It doesn't guess types, so calls on objects (`obj.method()`), `system.*` functions and Java
classes aren't resolved. It shows a short message instead.

### Several cursors (Ctrl+D, Ctrl+F2)

![Ctrl+F2 renames tp to tank_path in both functions at once, then Ctrl+D picks only the ones in the first function and adds _1_only to them](docs/images/multi-cursor.gif)

*Above: **Ctrl+F2** on `tp` renames all 12 to `tank_path` at once. Then **Ctrl+D** picks only the
6 in the first function, **Right** moves past them, and typing adds `_1_only` to just those.*

- **Ctrl+D** (or **Ctrl+Shift+D**): the first press selects the word under the cursor. Each next press adds the
  next match (whole word, case-sensitive) as another cursor and wraps round to the top. Start
  from a selection to match that exact text instead.
- **Ctrl+F2** (or **Ctrl+Shift+L**): a cursor on every match at once.

### Snippets (word + Tab)

![Typing tryj and pressing Tab gives a try / except block; the body is typed in, then Tab jumps to the error message](docs/images/snippets.gif)

*Above: `tryj` + **Tab** writes a `try` / `except` that also catches Java errors. Type the body,
press **Tab** to jump to the message and type that too.*

Type a snippet's trigger and press **Tab**. `tread` + Tab gives

```python
qvs = system.tag.readBlocking(["[default]Folder/Tag"])
value = qvs[0].value
```

with the tag path selected, ready to type over. **Tab** goes to the next place to fill in
(`value`), **Shift+Tab** back. A place used
twice in a snippet (`${1:name}` ... `$1`) changes in both as you type. The whole snippet is one
Ctrl+Z. Tab only does this right after a trigger word; everywhere else it indents as usual.

It ships with four Ignition starters, `tread`, `twrite`, `logger` and `tryj` (try/except that
also catches **Java** errors, which a plain `except Exception` misses in Jython, and prints
them). The rest are yours to add.

**Tools > Master Ignition Helper > Snippets...** adds, changes and deletes them. They use
**the common JSON snippet format and syntax** of popular code editors (`${1:default}`, `$0`,
choices, `$CURRENT_DATE` and friends), so **Import** reads an editor's `python.json` as it is, and **Export** writes a file your
team can import. They're kept for you, on your PC
(`%USERPROFILE%\.ignition\master-ignition-helper\snippets.json`).

## Install

### Designer module (recommended)

Requires **Ignition 8.3** (built and tested against 8.3.11). It runs in the Designer only:
nothing runs on the gateway or in clients.

1. Download `master-ignition-helper-<version>.modl` from [Releases](../../releases).
2. Gateway web page → **Config → System → Modules → Install or Upgrade a Module** → choose the
   file.

#### Where to find it

Everything is under **Tools > Master Ignition Helper** in the Designer:

![The Designer's Tools menu with Master Ignition Helper open: Keyboard Shortcuts..., Snippets... and Guide](docs/images/tools-menu.png)

To remove it: **Config → System → Modules → Master Ignition Helper → Uninstall.**

### AutoHotkey v2 (no gateway install)

Requires Windows, [AutoHotkey v2](https://www.autohotkey.com/) **64-bit** and an Ignition 8.3
Designer (tested on 8.3.11 with its bundled Java 17).

1. Download [`ahk-v2/ignition-helper.ahk`](ahk-v2/ignition-helper.ahk) and run it.
2. **First run only:** it offers to turn on the Java Access Bridge (`jabswitch -enable`, which
   ships with the Designer's Java). Say Yes, then reopen the Designer once.

To turn the Access Bridge off again, run `jabswitch -disable` from the same Java `bin` folder.

AutoHotkey **v1.1**: same steps with [`ahk-v1/ignition-helper.ahk`](ahk-v1/ignition-helper.ahk).

## How it works

### Design rules

- **No screen coordinates, no clicks, ever.** Every part of the Designer (tabs, Project
  Browser, editors) is found by its role, name or type. Resizing the window, moving panels or
  using another monitor doesn't break anything.
- **Nothing runs in the background.** It only acts when you press one of its keys. Nothing
  polls the Designer.
- **Pass-through by default.** Any key it doesn't handle, or a key pressed where it doesn't
  apply, goes to the Designer untouched.
- **No network.** Neither version talks to anything outside the Designer.

### The module

It's plain Swing inside the Designer's JVM plus a few Designer SDK classes:

- **Changeable keys:** every key is looked up in a table of actions (the defaults plus your
  changes), and the action decides where it applies. The menu comes from the Designer SDK's
  `getModuleMenu()`.
- **Snippets:** Tab is checked first: right after a trigger word it puts the snippet in as one
  edit, then follows the places to fill in as you type (a place used twice reuses the
  several-cursors code). Snippet files are read and written by a small built-in JSON reader, so
  there are no extra libraries.
- **Keys:** a single `KeyEventDispatcher` sees each key before any component does, so Ctrl+Tab
  isn't eaten by Swing's focus traversal. It only consumes its own keys.
- **Tabs:** the Designer's `TabbedResourceWorkspace` (a JIDE tabbed pane). Ctrl+W uses
  Ignition's own `close(path)`, which commits the editor into the project exactly like closing
  the tab with the mouse.
- **Code editors:** Ignition 8.3 has two kinds. Script Library scripts use JIDE's `CodeEditor`;
  event scripts and the rest use `RSyntaxTextArea`. One small adapter handles both.
- **Quick open:** the list comes from the project's resources. Opening does exactly what a
  double-click in the Project Browser does, so every resource type opens in its own workspace.
- **Reopen closed tab:** an AWT container listener notices when a resource tab is removed from
  any workspace and records its path and cursor position.
- **Go to / peek definition:** the dotted name under the cursor is split into script + name,
  longest script first (`a.b.c` tries script `a/b/c`, then `a/b` + `c`, then `a` + `b.c`). The
  script's code is the open editor's text, or the resource's saved `code.py`. The peek is a
  read-only `RSyntaxTextArea` with a light or dark theme matching the editor.
- **Several cursors:** the editor's own caret is the main cursor; the others are kept by the
  module and painted through the editor's highlighter. While they're on, the module applies
  each key at every cursor inside one compound edit, so one Ctrl+Z undoes it everywhere.
- **Copy / delete line:** one insert or removal of the whole lines under the cursor or
  selection, as one undo step.
- **Pure logic is tested on its own:** name lookup, function parsing, fuzzy matching, the
  tabs/spaces guard, copy/delete line and the multi-cursor edits are plain Java with self-tests that
  need no Ignition.

### The AutoHotkey versions

The Designer is a Java Swing app, which Windows sees as one opaque window. The **Java Access
Bridge** exposes its parts to Windows, and the script calls `windowsaccessbridge-64.dll` directly:

- **Tabs:** the largest visible tab list is the editor workspace; tabs are switched through the
  bridge's selection API.
- **Code:** the editable, multi-line text inside the selected tab. It's read in pieces, and the
  cursor is moved with `setCaretPosition`.
- **Quick open:** the Project Browser's rows have no names through the bridge, so the script
  drives Ignition's own Filter box instead of building a list.

It needs no compiled binary and no extra libraries, which is useful on locked-down PCs that only
allow signed programs.

## Known issues

- **Go to definition doesn't guess types:** `obj.method()`, `system.*` and Java classes aren't
  resolved.

## Build the module from source

Two ways, both need **JDK 17**.

**1. Local build against your own Designer's jars** (no downloads besides the JDK):

```powershell
powershell -ExecutionPolicy Bypass -File module\build-local.ps1 -Jdk "<path to JDK 17>"
```

It compiles against the jars your Designer Launcher already cached under
`%USERPROFILE%\.ignition\cache`, so it builds against exactly the Ignition version you run. It
then runs the self-tests and zips the `.modl`. Output goes to `module\build-local\`.
`build-local.ps1 -Test` runs only the self-tests, with no Ignition needed.

**2. Gradle with Inductive Automation's module-tools plugin** (the standard SDK route):

```powershell
cd module
gradle wrapper --gradle-version 8.10.2
.\gradlew.bat build
```

### Signing your own build

The signing key is **not** in this repository. To sign your own build, use Inductive Automation's
[module-signer](https://github.com/inductiveautomation/module-signer).

## Repository layout

| Path | What |
|---|---|
| `module/` | The Designer module: Java sources, self-tests, `build-local.ps1`, Gradle files, `tools/SignModl.java`, `license.html` (the license shown on install) |
| `ahk-v2/` | AutoHotkey v2 script, plus `tools/jab-dump.ahk`, which dumps the Designer's accessibility tree |
| `ahk-v1/` | AutoHotkey v1.1 script and dump tool |
| `tests/` | Test files shared by all versions, for example `indent-sample.py` with the tricky tabs/spaces cases |

## Roadmap

### Planned

- **Most-recent-tab toggle:** jump back and forth between the last two scripts, like Alt+Tab.

### Ideas (not committed)

- **Go to symbol in project:** a function list across *all* project scripts, not just the
  current one (`project.utils.parseTag` → opens the script at that line).
- **Back / forward:** return to where the cursor was before a jump (Alt+Left/Right).
- **Ctrl+click go to definition**, and **find references** (Shift+F12): every place in the
  project library that calls a function.
- **Team defaults:** one set of keys for everyone on a gateway, on top of which each user can
  still change their own.
- **Team snippets:** read-only snippets from a shared folder everyone points to, next to their
  own (today a team shares them with Export / Import).

Ideas and votes are welcome. Open an issue and say which of these you'd actually use.

## Contributing

Bug reports are most useful with:

- your Ignition version,
- which version of the helper you use (module, AHK v2 or AHK v1),
- what you pressed, what happened, and what you expected.

If Ignition moves something in an update, `ahk-v2/tools/jab-dump.ahk <out.txt>` dumps the
Designer's whole accessibility tree, which is usually enough to find where it went.

Pull requests are welcome. Please keep to the design rules above: no coordinates, no polling,
and pass through anything you don't handle.

## License

[MIT](LICENSE).

Ignition is a trademark of Inductive Automation. This project is not affiliated with Inductive
Automation.
