# The guide page (Tools > Master Ignition Helper > Guide)

`guide.html` is shown in a window inside the Designer, with Swing's HTML viewer (old HTML 3.2 and a
little CSS: headings, paragraphs, lists, tables, bold, links and images; no JavaScript, no video).
This README is not put in the module.

## Adding a GIF (or a PNG/JPG)
Save the file **in this folder** with one of these names. It shows up at the next build; while a
file is missing, its spot is simply left out.

| File | Section |
|---|---|
| `tabs.gif` | Tabs: next/previous, Ctrl+1..9, close, reopen |
| `quick-open.gif` | Ctrl+T, typing part of a name, and `>` for functions |
| `functions.gif` | Ctrl+Shift+Down/Up and the function list |
| `go-to-definition.gif` | F12 |
| `peek-definition.gif` | Alt+F12 |
| `multi-cursor.gif` | Ctrl+D and Ctrl+F2 |
| `lines.gif` | Alt+Shift+Down/Up and Ctrl+Shift+Delete |
| `snippets.gif` | `tread` + Tab, filling in with Tab, and the Snippets window |
| `save-check.gif` | Ctrl+S with spaces in the indentation |
| `shortcuts.gif` | The Keyboard Shortcuts window |

For another spot, put `<!--gif:name.gif-->` in `guide.html` where it goes.

- Keep each one **small** (about 900 px wide at most and under ~1.5 MB): every file in this folder
  goes into the module, and every Designer downloads the module.
- Animated GIFs play in the window. They are shown at their own size.

## Videos
The window can't play video. Put videos online (YouTube, GitHub, the company's SharePoint) and add
a link in `guide.html`, for example
`<p><a href="https://www.youtube.com/watch?v=...">Watch the video (2 min)</a></p>`.
Clicking it opens the video in the user's own browser.

## Keys in the text
Write `{{quickOpen}}` (an action id from `Shortcuts.java`) instead of a key name: the window shows
the user's own keys there, so the text stays right after they change a key. `<!--KEYS-->` is the
table of every key, `<!--SNIPPETS-->` the table of the user's snippets.

Other links: `#tabs` jumps to `<a name="tabs">`, `action:shortcuts` opens Keyboard Shortcuts and
`action:snippets` opens Snippets.
