; ignition-helper.ahk - keyboard helpers for the Ignition Designer's script editor.
;
; Uses the Java Access Bridge to find the Designer's parts by role and name, never by screen
; position, so it keeps working when the window is resized or panels are moved.
;
; Hotkeys (only while an Ignition Designer window is active):
;   Ctrl+Tab        next script tab      (browser and code-editor style)
;   Ctrl+Shift+Tab  previous script tab  (browser and code-editor style)
;   Ctrl+PgDn       next script tab      (the Designer's own keys, now work from anywhere)
;   Ctrl+PgUp       previous script tab
;   Ctrl+1 .. 8     jump to the 1st .. 8th script tab (browser and code-editor style)
;   Ctrl+9          jump to the last script tab
;   Ctrl+T          quick open: cursor goes to the Project Browser's Filter box; type part of
;                   a name, then Enter opens the first match, Down picks another match in the
;                   tree (Enter opens it), Esc cancels. The filter is cleared afterwards and the
;                   cursor goes to the code.
;   Ctrl+Shift+Down next def/class in the current script   (only while the cursor is in code;
;   Ctrl+Shift+Up   previous def/class                      elsewhere the keys pass through)
;   Ctrl+Shift+O    go-to-function list for the current script: type to filter, Up/Down,
;                   Enter jumps, Esc closes (an editor's "Go to Symbol")
;   Ctrl+S          tabs/spaces guard first: if a line in an open script starts with spaces
;                   (Jython here is tabs-only), ask to convert them to tabs, save anyway or cancel
; Ctrl+2 passes through to Vision's "Customizer 2" while a Vision window/Perspective view is the
; current tab (a named tab with no code editor).
;
; The unnamed "Scripting" home tab is never counted or switched to.
;
; Command-line test mode (no hotkeys, runs once against the Designer and prints the result; it
; does not stop a running hotkey copy):
;   AutoHotkeyU64.exe ignition-helper.ahk next|prev|last|1..8|status   (status changes nothing)
;   AutoHotkeyU64.exe ignition-helper.ahk find <text>   (filter, select the first match, clear)
;   AutoHotkeyU64.exe ignition-helper.ahk funcs [chunk] (list def/class of the current script;
;                                                        with chunk: check the chunked text read)
;   AutoHotkeyU64.exe ignition-helper.ahk fnext|fprev   (move the cursor to the next/prev def)
;   AutoHotkeyU64.exe ignition-helper.ahk indent <file> [out] (tabs/spaces check of a local .py
;                                                        file; writes the converted text to out)
;   AutoHotkeyU64.exe ignition-helper.ahk guard         (tabs/spaces check of all open scripts,
;                                                        read-only)
;
; Needs 64-bit AutoHotkey v1.1 and the Java Access Bridge enabled (jabswitch -enable).
; Never activate the Designer from here: AHK's WinActivate may tap Alt, which arms the Java menu bar.
#NoEnv
#SingleInstance Off  ; test runs must not replace the hotkey copy; see CloseOtherHotkeyCopies()
#Persistent
SetBatchLines, -1
SetTitleMatchMode, 2

global JAB := {}
global DESIGNER := "Ignition Designer ahk_class SunAwtFrame"
global QO := {armed: false}  ; quick-open state while Ctrl+T is in progress
global PK := ""              ; go-to-function list state while it is open
global PickQuery, PickList   ; its GUI controls
global INDENT_UNIT := 4      ; spaces per tab when converting, unless a script clearly uses 2
; The bridge's setTextContents carries at most 1024 characters (MAX_STRING_SIZE in the JDK's
; AccessBridgePackages.h) and silently drops the rest: converting a longer script that way kept
; only its first 1024 characters, and the save deleted the rest (2026-12-09). So Ctrl+S only
; converts scripts that fit, before and after; longer ones are listed to fix by hand.
global BRIDGE_WRITE_MAX := 1023
JabInit()

mode := A_Args[1]
if (mode = "bridge") {  ; read-only: is the Access Bridge on, and which jabswitch would be used
    FileAppend, % "enabled: " (BridgeEnabled() ? "yes" : "no") "  (" BridgePropsFile() ")`njabswitch: " FindJabswitch() "`n", *
    ExitApp, 0
}
if (mode = "indent") {  ; needs no Designer
    FileRead, src, % A_Args[2]
    src := StrReplace(src, "`r`n", "`n")
    r := IndentIssues(src)
    s := A_Args[2] ": " r.bad.Length() " line(s) to convert, unit " r.unit
    for _, i in r.bad
        s .= "`n  line " i ": [" ShowWs(r.oldLines[i]) "] -> [" ShowWs(r.newLines[i]) "]" (r.leftover[i] ? "  (spaces left over)" : "")
    why := ConvertProblem(src, r)
    if (why != "")
        s .= "`n  NOT converted: " why
    if (A_Args[3] != "") {  ; like Ctrl+S: a script that isn't safe to convert stays as it is
        FileDelete, % A_Args[3]
        FileAppend, % JoinLines(why != "" ? r.oldLines : r.newLines), % "*" A_Args[3], UTF-8-RAW  ; *: keep `n as is
    }
    FileAppend, %s%`n, *
    ExitApp, 0
}
if (mode != "") {
    WinGet, hwnd, ID, %DESIGNER%
    if !hwnd {
        FileAppend, no Ignition Designer window found`n, *
        ExitApp, 1
    }
    t0 := A_TickCount
    if (mode = "find")
        r := FindTest(hwnd, A_Args[2])
    else if (mode = "funcs" || mode = "fnext" || mode = "fprev")
        r := FunctionTest(hwnd, mode)
    else if (mode = "guard")
        r := GuardTest(hwnd)
    else
        r := SwitchTab(hwnd, mode)
    FileAppend, % r " (" (A_TickCount - t0) " ms)`n", *
    ExitApp, 0
}
CloseOtherHotkeyCopies()
EnsureBridge()
return

#If WinActive(DESIGNER)
$^Tab::Notify(SwitchTab(WinExist("A"), "next"))
$^+Tab::Notify(SwitchTab(WinExist("A"), "prev"))
$^PgDn::Notify(SwitchTab(WinExist("A"), "next"))
$^PgUp::Notify(SwitchTab(WinExist("A"), "prev"))
$^1::Notify(SwitchTab(WinExist("A"), 1))
$^2::CtrlTwo()
$^3::Notify(SwitchTab(WinExist("A"), 3))
$^4::Notify(SwitchTab(WinExist("A"), 4))
$^5::Notify(SwitchTab(WinExist("A"), 5))
$^6::Notify(SwitchTab(WinExist("A"), 6))
$^7::Notify(SwitchTab(WinExist("A"), 7))
$^8::Notify(SwitchTab(WinExist("A"), 8))
$^9::Notify(SwitchTab(WinExist("A"), "last"))
$^t::Notify(QuickOpenStart(WinExist("A")))
$^+Down::JumpFunction(1, "^+{Down}")
$^+Up::JumpFunction(-1, "^+{Up}")
$^+o::FunctionPicker()
$^s::SaveGuard()
#If PK && WinActive("ahk_id " PK.gui)
Up::PickMove(-1)
Down::PickMove(1)
PgUp::PickMove(-10)
PgDn::PickMove(10)
Enter::PickAccept()
NumpadEnter::PickAccept()
Esc::PickClose("", true)
#If QO.armed && WinActive(DESIGNER)
$Enter::QuickOpenKey("Enter")
$NumpadEnter::QuickOpenKey("NumpadEnter")
$Down::QuickOpenKey("Down")
$Esc::QuickOpenKey("Esc")
#If

; --- Tab switching ----------------------------------------------------------------------------

; Ctrl+2 is also Vision's "Customizer 2". Let it through while the current tab is a named tab
; without a code editor (a Vision window or Perspective view being edited).
CtrlTwo() {
    r := SwitchTab(WinExist("A"), 2, true)
    if (r = "PASS")
        Send, ^2
    else
        Notify(r)
}

; Select a named tab in the editor workspace, then put the keyboard focus in its code editor.
; how: "next", "prev", "last", "status" (read-only), or a 1-based position among the named tabs.
; passOnNonScript: return "PASS" (do nothing) if the current tab is named but has no code editor.
SwitchTab(hwnd, how, passOnNonScript := false) {
    op := NewOp(hwnd)
    if !IsObject(op)
        return op
    try {
        t := EditorTabs(op)
        if !t
            return "ERR editor tab list not found"
        names := t.names, sel := t.sel, count := t.count
        if (passOnNonScript && sel >= 0 && names[sel] != "") {
            page := Child(op, t.ac, sel)
            if !(page && FindEditor(op, page))
                return "PASS"
        }

        ; Only named tabs count: the "Scripting" home page has no name.
        named := []
        Loop, %count%
            if (names[A_Index - 1] != "")
                named.Push(A_Index - 1)
        if (named.Length() = 0)
            return "no script tabs open"
        if (how = "status") {  ; read-only: list the tabs, * marks the selected one
            s := ""
            for _, i in named
                s .= (s = "" ? "" : " ") (i = sel ? "*" : "") names[i]
            return s
        }

        target := -1
        if (how = "next" || how = "prev") {
            ; Step from the selected tab in that direction, skipping unnamed tabs, wrapping around.
            dir := how = "next" ? 1 : -1, i := sel < 0 ? 0 : sel
            Loop, %count% {
                i := Mod(i + dir + count, count)
                if (names[i] != "") {
                    target := i
                    break
                }
            }
        } else if (how = "last") {
            target := named[named.Length()]
        } else if (how >= 1 && how <= named.Length()) {
            target := named[how]
        } else {
            return "no script #" how " (" named.Length() " open)"
        }
        if (target = sel)
            return "already on " names[sel]

        DllCall(JAB.addAccessibleSelectionFromContext, "Int", op.vm, "Int64", t.ac, "Int", target)
        focused := FocusEditorIn(op, t.ac, target)
        return (sel >= 0 ? names[sel] : "?") " -> " names[target] (focused ? "" : " (editor not focused)")
    } finally {
        ReleaseOp(op)
    }
}

; Read the editor workspace's tabs: {ac, names[0-based], sel, count}, or "" if not found.
EditorTabs(op) {
    op.best := 0, op.bestArea := 0
    FindEditorTabList(op, op.root, 0)
    if !op.best
        return ""
    tabs := op.best
    count := Info(op.vm, tabs).kids
    names := [], sel := -1
    Loop, %count% {
        i := A_Index - 1
        c := Child(op, tabs, i)
        ci := c ? Info(op.vm, c) : ""
        names[i] := ci ? ci.name : ""
        if (ci && HasState(ci, "selected"))
            sel := i
    }
    return {ac: tabs, names: names, sel: sel, count: count}
}

; Walk only the visible ("showing") part of the tree and keep the largest page tab list:
; that is the main editor workspace (the Project and Tags panels are much smaller).
FindEditorTabList(op, ac, depth) {
    i := Info(op.vm, ac)
    if !i || (depth > 0 && !HasState(i, "showing"))
        return
    if (i.role = "page tab list") {
        area := i.w * i.h
        if (area > op.bestArea)
            op.best := ac, op.bestArea := area
    }
    if (i.role = "tree" || i.role = "table" || i.role = "list" || i.role = "text")
        return  ; big collections and text never contain the tab list
    Loop, % i.kids {
        c := Child(op, ac, A_Index - 1)
        if c
            FindEditorTabList(op, c, depth + 1)
    }
}

; Put the cursor in the code editor of tab `index` (its content may appear a moment later).
; Returns the editor's Java object (owned by op), or 0.
FocusEditorIn(op, tabs, index) {
    Loop, 10 {
        page := Child(op, tabs, index)
        editor := page ? FindEditor(op, page) : 0
        if editor
            return DllCall(JAB.requestFocus, "Int", op.vm, "Int64", editor, "Int") ? editor : 0
        Sleep, 20
    }
    return 0
}

; First visible editable multi-line text area under ac: the script's code editor.
FindEditor(op, ac) {
    i := Info(op.vm, ac)
    if !i || !HasState(i, "showing")
        return 0
    if (i.role = "text" && HasState(i, "editable") && HasState(i, "multiple line"))
        return ac
    if (i.role = "tree" || i.role = "table" || i.role = "list")
        return 0
    Loop, % i.kids {
        c := Child(op, ac, A_Index - 1)
        if (c && (found := FindEditor(op, c)))
            return found
    }
    return 0
}

; Name of the selected editor tab and focus its code editor (if it has one).
FocusCurrentEditor(hwnd) {
    op := NewOp(hwnd)
    if !IsObject(op)
        return 0
    try {
        t := EditorTabs(op)
        return (t && t.sel >= 0) ? FocusEditorIn(op, t.ac, t.sel) : 0
    } finally {
        ReleaseOp(op)
    }
}

CurrentTabName(hwnd) {
    op := NewOp(hwnd)
    if !IsObject(op)
        return ""
    try {
        t := EditorTabs(op)
        return (t && t.sel >= 0) ? t.names[t.sel] : ""
    } finally {
        ReleaseOp(op)
    }
}

; --- Quick open (Ctrl+T) ----------------------------------------------------------------------
; The Project Browser's tree rows have no accessible names, so the matching is done by
; Ignition's own Filter box; this only drives it from the keyboard.

QuickOpenStart(hwnd) {
    QuickOpenDisarm()
    op := NewOp(hwnd)
    if !IsObject(op)
        return op
    op.trees := {}
    FindProjectFilter(op, op.root, 0, "")
    op.tree := op.filter ? op.trees[op.filterTab] : 0
    if (!op.filter || !op.tree) {
        ReleaseOp(op)
        return "ERR Project Browser filter not found (is the Project panel open?)"
    }
    op.startTab := CurrentTabName(hwnd)
    DllCall(JAB.setTextContents, "Int", op.vm, "Int64", op.filter, "WStr", "", "Int")
    DllCall(JAB.requestFocus, "Int", op.vm, "Int64", op.filter, "Int")
    op.armed := true
    QO := op
    return "ok"
}

; Enter / Down / Esc while quick open is armed. Keys pass through untouched when the cursor is
; no longer in the filter box or the Project Browser tree.
QuickOpenKey(key) {
    vm := QO.vm
    inFilter := Focused(vm, QO.filter)
    inTree := !inFilter && Focused(vm, QO.tree)
    if (!inFilter && !inTree) {
        QuickOpenDisarm()
        Send, {%key%}
        return
    }
    if (key = "Esc") {
        QuickOpenFinish(false)
        return
    }
    if inTree {
        if (key = "Down") {
            Send, {Down}  ; moving through the matches is Ignition's own tree navigation
            return
        }
    } else {
        if (TextLength(vm, QO.filter) = 0)
            return  ; nothing typed yet: Enter/Down would open whatever is first in the project
        leaf := FirstLeaf(QO, QO.tree)
        if !leaf {
            Notify("ERR no match")
            return
        }
        DllCall(JAB.clearAccessibleSelectionFromContext, "Int", vm, "Int64", QO.tree)
        DllCall(JAB.addAccessibleSelectionFromContext, "Int", vm, "Int64", leaf.parent, "Int", leaf.index)
        DllCall(JAB.requestFocus, "Int", vm, "Int64", QO.tree, "Int")
        if !WaitFocus(vm, QO.tree, 500) {
            Notify("ERR could not move to the Project Browser")
            return
        }
        if (key = "Down")
            return  ; first match is selected in the tree; arrows move, Enter opens
    }
    Send, {Enter}  ; the Project Browser opens the selected resource on Enter
    QuickOpenFinish(true)
}

; Clear the filter, put the cursor in the code, release everything.
QuickOpenFinish(opened) {
    hwnd := QO.hwnd
    if opened {
        ; Wait for the opened resource to show in the editor (up to 2 s).
        Loop, 20 {
            Sleep, 100
            if (CurrentTabName(hwnd) != QO.startTab)
                break
        }
    }
    DllCall(JAB.setTextContents, "Int", QO.vm, "Int64", QO.filter, "WStr", "", "Int")
    QuickOpenDisarm()
    FocusCurrentEditor(hwnd)
}

QuickOpenDisarm() {
    if IsObject(QO.acquired)
        ReleaseOp(QO)
    QO := {armed: false}
}

; Find the Project Browser's filter box: an editable single-line [text] right after a
; [label] "Filter", inside the page tab list named "Project". Also remember the first [tree]
; of every page tab list, so the tree next to the filter can be picked afterwards.
FindProjectFilter(op, ac, depth, tabList) {
    i := Info(op.vm, ac)
    if !i || (depth > 0 && !HasState(i, "showing"))
        return
    if (i.role = "page tab list")
        tabList := i.name
    if (i.role = "tree") {
        if !op.trees.HasKey(tabList)
            op.trees[tabList] := ac
        return
    }
    if (i.role = "table" || i.role = "list" || i.role = "text")
        return
    afterFilterLabel := false
    Loop, % i.kids {
        c := Child(op, ac, A_Index - 1)
        if !c
            continue
        ci := Info(op.vm, c)
        if (afterFilterLabel && ci && ci.role = "text" && HasState(ci, "editable") && HasState(ci, "single line")
            && (!op.filter || (tabList = "Project" && op.filterTab != "Project")))
            op.filter := c, op.filterTab := tabList
        afterFilterLabel := ci && ci.role = "label" && ci.name = "Filter"
        FindProjectFilter(op, c, depth + 1, tabList)
    }
}

; First leaf of the (filtered) tree, depth first: {parent, index, ac}, or "" if the tree is empty.
FirstLeaf(op, node) {
    n := Info(op.vm, node).kids
    Loop, %n% {
        c := Child(op, node, A_Index - 1)
        if !c
            continue
        if (Info(op.vm, c).kids = 0)
            return {parent: node, index: A_Index - 1, ac: c}
        if (r := FirstLeaf(op, c))
            return r
    }
    return ""
}

; Test mode: set the filter, select the first match in the tree (no keys sent), then clear.
FindTest(hwnd, text) {
    op := NewOp(hwnd)
    if !IsObject(op)
        return op
    try {
        op.trees := {}
        FindProjectFilter(op, op.root, 0, "")
        tree := op.filter ? op.trees[op.filterTab] : 0
        if !tree
            return "ERR Project Browser filter not found"
        DllCall(JAB.setTextContents, "Int", op.vm, "Int64", op.filter, "WStr", text, "Int")
        Sleep, 500
        leaf := FirstLeaf(op, tree)
        if !leaf {
            r := "no match for """ text """"
        } else {
            DllCall(JAB.clearAccessibleSelectionFromContext, "Int", op.vm, "Int64", tree)
            DllCall(JAB.addAccessibleSelectionFromContext, "Int", op.vm, "Int64", leaf.parent, "Int", leaf.index)
            Sleep, 100
            r := "first match for """ text """ selected=" (HasState(Info(op.vm, leaf.ac), "selected") ? "yes" : "NO")
        }
        DllCall(JAB.setTextContents, "Int", op.vm, "Int64", op.filter, "WStr", "", "Int")
        return r " (filter in panel """ op.filterTab """)"
    } finally {
        ReleaseOp(op)
    }
}

; --- Functions in the current script ---------------------------------------------------------

; The whole text of an editor, read in chunks through the bridge.
; The range's end index is inclusive (checked: 0..6 returns 7 characters), and exactly that many
; characters are taken from the buffer. In AHK v1.1.37 StrGet's positive Length is an exact
; count (nulls included) and a negative one returns nothing.
EditorText(vm, ac, chunk := 8000) {
    n := TextLength(vm, ac), text := "", pos := 0
    VarSetCapacity(buf, 2 * 8002, 0)
    while (pos < n) {
        last := Min(pos + chunk - 1, n - 1)
        ; (its BOOL result is not reliable: it reports failure even when the text arrives)
        DllCall(JAB.getAccessibleTextRange, "Int", vm, "Int64", ac, "Int", pos, "Int", last
              , "Ptr", &buf, "Short", 8001, "Int")
        text .= StrGet(&buf, last - pos + 1, "UTF-16")
        pos := last + 1
    }
    return text
}

Caret(vm, ac) {
    VarSetCapacity(ti, 12, 0)
    DllCall(JAB.getAccessibleTextInfo, "Int", vm, "Int64", ac, "Ptr", &ti, "Int", 0, "Int", 0, "Int")
    return NumGet(ti, 4, "Int")
}

; Every def/class line: {name (Outer.inner), kind, line (1-based), offset (of the keyword)}.
ParseFunctions(text) {
    fns := [], stack := [], offset := 0
    Loop, Parse, text, `n
    {
        if RegExMatch(A_LoopField, "^([ \t]*)(def|class)[ \t]+(\w+)", m) {
            indent := StrLen(m1)
            while (stack.Length() && stack[stack.Length()].indent >= indent)
                stack.Pop()
            prefix := ""
            for _, s in stack
                prefix .= s.name "."
            fns.Push({name: prefix m3, kind: m2, line: A_Index, offset: offset + indent})
            stack.Push({indent: indent, name: m3})
        }
        offset += StrLen(A_LoopField) + 1
    }
    return fns
}

LineOf(text, index) {
    StrReplace(SubStr(text, 1, index), "`n", "", count)
    return count + 1
}

; Index into fns of the next (dir=1) / previous (dir=-1) def/class relative to the caret line.
NeighbourFunction(fns, caretLine, dir) {
    if (dir > 0) {
        for i, f in fns
            if (f.line > caretLine)
                return i
    } else {
        i := fns.Length()
        while (i >= 1) {
            if (fns[i].line < caretLine)
                return i
            i--
        }
    }
    return 0
}

; The code editor that has keyboard focus in the Designer window: an op with op.editor, or "".
FocusedEditorOp(hwnd) {
    vm := 0, ac := 0
    if !DllCall(JAB.getAccessibleContextWithFocus, "Ptr", hwnd, "Int*", vm, "Int64*", ac, "Int")
        return ""
    op := {hwnd: hwnd, vm: vm, root: 0, acquired: [ac]}
    i := Info(vm, ac)
    if !(i && i.role = "text" && HasState(i, "editable") && HasState(i, "multiple line")) {
        ReleaseOp(op)
        return ""
    }
    op.editor := ac
    return op
}

; Ctrl+Shift+Down/Up: move the cursor to the next/previous def or class line.
JumpFunction(dir, key) {
    op := FocusedEditorOp(WinExist("A"))
    if !op {
        Send, %key%  ; not in code: keep the Designer's own meaning (e.g. Vision "Resize Top")
        return
    }
    try {
        text := EditorText(op.vm, op.editor)
        fns := ParseFunctions(text)
        i := NeighbourFunction(fns, LineOf(text, Caret(op.vm, op.editor)), dir)
        if i
            DllCall(JAB.setCaretPosition, "Int", op.vm, "Int64", op.editor, "Int", fns[i].offset, "Int")
    } finally {
        ReleaseOp(op)
    }
}

; Ctrl+Shift+O: a small list of the script's def/class names over the Designer.
FunctionPicker() {
    hwnd := WinExist("A")
    op := FocusedEditorOp(hwnd)
    if !op {
        Send, ^+o
        return
    }
    text := EditorText(op.vm, op.editor)
    fns := ParseFunctions(text)
    if !fns.Length() {
        ReleaseOp(op)
        Notify("ERR no def or class in this script")
        return
    }
    PK := {op: op, fns: fns, shown: [], hwnd: hwnd}
    Gui, Pick:New, +AlwaysOnTop -Caption +Border +ToolWindow +HwndGuiHwnd
    Gui, Pick:Margin, 6, 6
    Gui, Pick:Font, s10, Consolas
    Gui, Pick:Add, Edit, w560 vPickQuery gPickFilter
    Gui, Pick:Add, ListBox, w560 r16 vPickList gPickClick AltSubmit
    PK.gui := GuiHwnd
    PickFill("", LineOf(text, Caret(op.vm, op.editor)))
    WinGetPos, x, y, w, , ahk_id %hwnd%
    Gui, Pick:Show, % "x" (x + (w - 574) // 2) " y" (y + 120), Go to function
    SetTimer, PickWatch, 150
}

; Fill the list: names containing the typed text first, then fuzzy (letters in order) matches,
; each group in file order. caretLine preselects the function the cursor is in.
PickFill(query, caretLine := 0) {
    shown := [], items := ""
    fuzzy := "i)"
    Loop, Parse, query
        fuzzy .= "\Q" A_LoopField "\E.*"
    for _, pass in [1, 2]
        for _, f in PK.fns {
            hit := (query = "" || InStr(f.name, query))
            if (pass = 1 ? hit : (!hit && RegExMatch(f.name, fuzzy)))
                shown.Push(f)
        }
    pre := 1
    for i, f in shown {
        items .= "|" f.name "   :" f.line
        if (caretLine && f.line <= caretLine)
            pre := i
    }
    PK.shown := shown
    GuiControl, Pick:, PickList, % items = "" ? "|" : items
    if shown.Length()
        GuiControl, Pick:Choose, PickList, %pre%
}

PickFilter() {
    GuiControlGet, q, Pick:, PickQuery
    PickFill(q)
}

PickClick(ctrl := 0, event := "") {
    if (event = "DoubleClick")
        PickAccept()
}

PickMove(d) {
    n := PK.shown.Length()
    if !n
        return
    GuiControlGet, i, Pick:, PickList
    i := Max(1, Min(n, (i ? i : 1) + d))
    GuiControl, Pick:Choose, PickList, %i%
}

PickAccept() {
    GuiControlGet, i, Pick:, PickList
    PickClose(i ? PK.shown[i] : "", true)
}

; Close the list; with a function, move the cursor there. refocus: give the Designer and its
; code editor the keyboard back (not when the user clicked away to something else).
PickClose(f, refocus) {
    SetTimer, PickWatch, Off
    if !PK
        return
    op := PK.op, hwnd := PK.hwnd
    PK := ""
    Gui, Pick:Destroy
    if refocus {
        ; This process owns the foreground right now, so a plain SetForegroundWindow works
        ; (no WinActivate: it may tap Alt, which arms the Java menu bar).
        DllCall("SetForegroundWindow", "Ptr", hwnd)
        WinWaitActive, ahk_id %hwnd%,, 1
        DllCall(JAB.requestFocus, "Int", op.vm, "Int64", op.editor, "Int")
        Sleep, 30
        if IsObject(f)
            DllCall(JAB.setCaretPosition, "Int", op.vm, "Int64", op.editor, "Int", f.offset, "Int")
    }
    ReleaseOp(op)
}

PickWatch() {
    if (PK && !WinActive("ahk_id " PK.gui))
        PickClose("", false)
}

; Test mode: list the current script's functions, or jump to the next/previous one.
FunctionTest(hwnd, mode) {
    op := NewOp(hwnd)
    if !IsObject(op)
        return op
    try {
        t := EditorTabs(op)
        if (!t || t.sel < 0)
            return "ERR no editor tab"
        page := Child(op, t.ac, t.sel)
        editor := page ? FindEditor(op, page) : 0
        if !editor
            return "ERR the selected tab has no code editor"
        text := EditorText(op.vm, editor), caret := Caret(op.vm, editor)
        fns := ParseFunctions(text), line := LineOf(text, caret)
        head := t.names[t.sel] ": " StrLen(text) "/" TextLength(op.vm, editor) " chars read, caret line " line
        if (A_Args[2] != "")  ; test the chunked reading with a tiny chunk size
            head .= ", chunk " A_Args[2] " read identical=" (EditorText(op.vm, editor, A_Args[2]) == text ? "yes" : "NO")
        if (mode = "funcs") {
            s := ""
            for _, f in fns
                s .= "`n  line " f.line ": " f.kind " " f.name
            return head ", " fns.Length() " def/class:" s
        }
        i := NeighbourFunction(fns, line, mode = "fnext" ? 1 : -1)
        if !i
            return head ", no " (mode = "fnext" ? "next" : "previous") " function"
        ok := DllCall(JAB.setCaretPosition, "Int", op.vm, "Int64", editor, "Int", fns[i].offset, "Int")
        Sleep, 50
        return head " -> " fns[i].name " (line " fns[i].line "), setCaret=" ok ", caret now line " LineOf(text, Caret(op.vm, editor))
    } finally {
        ReleaseOp(op)
    }
}

; --- Tabs/spaces guard (Ctrl+S) ---------------------------------------------------------------

SaveGuard() {
    hwnd := WinExist("A")
    op := NewOp(hwnd)
    if !IsObject(op) {
        Send, ^s
        return
    }
    try {
        try {
            found := CollectIndentIssues(op, hwnd)
        } catch e {
            ; the check failed: still save, as Ctrl+S would without the helper, and say so
            Notify("ERR tabs/spaces check failed, saved without it: " (IsObject(e) ? e.Message : e))
            Send, ^s
            return
        }
        if !found.Length() {
            Send, ^s
            return
        }
        safe := [], unsafe := [], other := []
        for _, it in found {
            it.why := ConvertProblem(it.text, it.r, TextLength(op.vm, it.ed))
            if (it.why = "")
                safe.Push(it)
            else if it.r.moved.Length()
                unsafe.Push(it)
            else
                other.Push(it)
        }
        msg := "Some lines are indented with spaces (Jython here is tabs-only):`n`n", left := 0
        msg .= ScriptList(found, false)
        for _, it in safe
            for _, x in it.r.leftover
                left++
        if left
            msg .= "`n" left " line(s) have spaces that don't make a whole tab; those keep the extra spaces.`n"
        if unsafe.Length()
            msg .= "`nNot converted, because converting would move a line into another block (these scripts mix tabs and spaces, and Jython counts a tab as 8 spaces). Fix by hand:`n" ScriptList(unsafe, true)
        if other.Length() {
            msg .= "`nNot converted, fix by hand (or use the Designer module's Ctrl+S):`n"
            for _, it in other
                msg .= "  " it.name ": " it.why "`n"
        }
        ; "save as it is" is the default button: Enter never converts by reflex
        choice := "Cancel"
        if safe.Length() {
            msg .= "`nYes`tconvert to tabs, then save`nNo`tsave as it is`nCancel`tdon't save"
            MsgBox, 0x40123, Ignition Helper: tabs/spaces, %msg%
            IfMsgBox, Yes
                choice := "Yes"
            IfMsgBox, No
                choice := "No"
        } else {
            msg .= "`nOK`tsave as it is`nCancel`tdon't save"
            MsgBox, 0x40031, Ignition Helper: tabs/spaces, %msg%
            IfMsgBox, OK
                choice := "No"
        }
        DllCall("SetForegroundWindow", "Ptr", hwnd)
        WinWaitActive, ahk_id %hwnd%,, 1
        failed := ""
        if (choice = "Yes")
            for _, it in safe
                if ((err := ApplyIndentFix(op, it)) != "")
                    failed .= "  " it.name ": " err "`n"
        if op.focused
            DllCall(JAB.requestFocus, "Int", op.vm, "Int64", op.focused, "Int")
        if (failed != "") {
            ; never save after a conversion that didn't come out exactly as checked
            msg := "Couldn't convert, so nothing was saved:`n`n" failed "`nFix the indentation by hand, then save."
            MsgBox, 0x40010, Ignition Helper: tabs/spaces, %msg%
            return
        }
        if (choice != "Cancel") {
            Sleep, 100
            Send, ^s
        }
    } finally {
        ReleaseOp(op)
    }
}

; Every open script tab of the current workspace, plus the focused code editor if it is
; somewhere else (an event script). Returns [{name, ed, text, r}] for those with issues;
; sets op.focused to the focused code editor (or 0).
CollectIndentIssues(op, hwnd) {
    eds := [], op.focused := 0
    t := EditorTabs(op)
    if t
        Loop, % t.count {
            name := t.names[A_Index - 1]
            if (name = "")
                continue
            page := Child(op, t.ac, A_Index - 1)
            ed := page ? FindAnyEditor(op, page, 10) : 0
            if ed
                eds.Push({name: name, ed: ed})
        }
    vm := 0, fac := 0
    if DllCall(JAB.getAccessibleContextWithFocus, "Ptr", hwnd, "Int*", vm, "Int64*", fac, "Int") {
        op.acquired.Push(fac)
        fi := Info(op.vm, fac)
        if (fi && fi.role = "text" && HasState(fi, "editable") && HasState(fi, "multiple line")) {
            op.focused := fac, dup := false
            for _, e in eds
                if DllCall(JAB.isSameObject, "Int", op.vm, "Int64", e.ed, "Int64", fac, "Int")
                    dup := true
            if !dup
                eds.Push({name: "the script you're in", ed: fac})
        }
    }
    found := []
    for _, e in eds {
        text := EditorText(op.vm, e.ed)
        r := IndentIssues(text)
        if r.bad.Length()
            found.Push({name: e.name, ed: e.ed, text: text, r: r})
    }
    return found
}

; Why a script can't be converted here, or "" if it can. charCount: the editor's own length
; (omit for a file).
ConvertProblem(text, r, charCount := -1) {
    if r.moved.Length()
        return "converting would move " LineList(r.moved) " into another block"
    if (StrLen(text) > BRIDGE_WRITE_MAX || StrLen(JoinLines(r.newLines)) > BRIDGE_WRITE_MAX)
        return "too long to rewrite safely from here (" StrLen(text) " characters; the Access Bridge writes at most " BRIDGE_WRITE_MAX ")"
    if (charCount >= 0 && StrLen(text) != charCount)
        return "couldn't read the whole script"
    if !OnlyIndentChanged(r.oldLines, r.newLines)
        return "the converted lines didn't match the originals"
    return ""
}

; The converted lines are the same lines, in the same number and order, and only the tabs and
; spaces at their start differ.
OnlyIndentChanged(oldLines, newLines) {
    if (oldLines.Length() != newLines.Length())
        return false
    for i, line in oldLines
        if !(LTrim(line, " `t") == LTrim(newLines[i], " `t"))
            return false
    return true
}

; Replace the editor's text with the converted one, then read it back: it must be exactly the
; converted text, else the original goes back. Keeps the cursor on the same spot if this is the
; editor being typed in. Returns "" when done, else what went wrong.
ApplyIndentFix(op, it) {
    newText := JoinLines(it.r.newLines)
    if !(EditorText(op.vm, it.ed) == it.text)
        return "the script changed since the check (nothing changed)"
    if ((why := ConvertProblem(it.text, it.r, TextLength(op.vm, it.ed))) != "")
        return why " (nothing changed)"
    isFocused := op.focused && DllCall(JAB.isSameObject, "Int", op.vm, "Int64", it.ed, "Int64", op.focused, "Int")
    caret := isFocused ? Caret(op.vm, it.ed) : -1
    DllCall(JAB.setTextContents, "Int", op.vm, "Int64", it.ed, "WStr", newText, "Int")
    if !ReadsBack(op, it.ed, newText) {
        DllCall(JAB.setTextContents, "Int", op.vm, "Int64", it.ed, "WStr", it.text, "Int")
        return "the script didn't come out as expected; "
             . (ReadsBack(op, it.ed, it.text) ? "the original text is back" : "the original text couldn't be put back, press Ctrl+Z")
    }
    if (caret < 0)
        return ""
    L := LineOf(it.text, caret)
    col := caret - LineOffset(it.r.oldLines, L)
    RegExMatch(it.r.oldLines[L], "^[ \t]*", oldLead)
    RegExMatch(it.r.newLines[L], "^[ \t]*", newLead)
    col := col <= StrLen(oldLead) ? Min(col, StrLen(newLead)) : col - StrLen(oldLead) + StrLen(newLead)
    DllCall(JAB.setCaretPosition, "Int", op.vm, "Int64", it.ed, "Int", LineOffset(it.r.newLines, L) + col, "Int")
    return ""
}

; The editor now holds exactly text (asked a few times: the write may land a moment later).
ReadsBack(op, ed, text) {
    Loop, 5 {
        Sleep, 60
        if (TextLength(op.vm, ed) = StrLen(text) && EditorText(op.vm, ed) == text)
            return true
    }
    return false
}

; Tabs-only check. Only lines that start a logical line count (not continuation lines inside
; brackets or after a backslash, not lines inside strings, not blank or comment-only lines):
; Python ignores the indentation of the others. Returns {bad: [line numbers],
; leftover: {line: true} (spaces that don't make a whole tab), unit, oldLines, newLines}.
IndentIssues(text) {
    lines := StrSplit(text, "`n"), starts := []
    inStr := "", depth := 0, cont := false
    for i, line in lines {
        starts[i] := (inStr = "" && depth = 0 && !cont)
        cont := false, comment := false, n := StrLen(line), j := 1
        while (j <= n) {
            c := SubStr(line, j, 1)
            if (inStr != "") {
                if (c = "\") {
                    j += 2
                    continue
                }
                if (StrLen(inStr) = 3 && SubStr(line, j, 3) == inStr) {
                    inStr := "", j += 3
                    continue
                }
                if (StrLen(inStr) = 1 && c == inStr)
                    inStr := ""
                j++
                continue
            }
            if (c = "#") {
                comment := true
                break
            }
            if (c = """" || c = "'") {
                if (SubStr(line, j, 3) == c c c) {
                    inStr := c c c, j += 3
                    continue
                }
                inStr := c
            } else if InStr("([{", c) {
                depth++
            } else if (InStr(")]}", c) && depth > 0) {
                depth--
            }
            j++
        }
        if (!comment && SubStr(RTrim(line, " `t`r"), 0) = "\")
            cont := true
        if (StrLen(inStr) = 1 && !cont)
            inStr := ""  ; a '...' string can't run past the end of the line
    }
    ; spaces per tab: 2 if every space-only indent is a multiple of 2 but not all of 4
    unit := INDENT_UNIT, all4 := true, all2 := true, any := false
    for i, line in lines
        if (starts[i] && RegExMatch(line, "^( +)[^ \t#]", m)) {
            any := true
            all4 := all4 && !Mod(StrLen(m1), 4)
            all2 := all2 && !Mod(StrLen(m1), 2)
        }
    if (any && !all4 && all2)
        unit := 2
    bad := [], leftover := {}, newLines := []
    for i, line in lines {
        newLines[i] := line
        if (!starts[i] || !RegExMatch(line, "^([ \t]*)([^ \t])", m) || m2 = "#" || !InStr(m1, " "))
            continue
        StrReplace(m1, "`t", "", tabs)
        spaces := StrLen(m1) - tabs
        newLines[i] := Repeat("`t", tabs + spaces // unit) Repeat(" ", Mod(spaces, unit)) SubStr(line, StrLen(m1) + 1)
        bad.Push(i)
        if Mod(spaces, unit)
            leftover[i] := true
    }
    return {bad: bad, leftover: leftover, unit: unit, oldLines: lines, newLines: newLines
        , moved: MovedLines(lines, newLines, starts, bad)}
}

; Lines converting would move into another block; empty = safe to convert. Jython (like Python 2)
; counts a tab as reaching the next multiple of 8 columns, so where a script mixes tabs and
; spaces, "1 tab = 4 spaces" can put a line into another block without any error. A script that
; already fails with an IndentationError has no meaning to keep, so converting it is allowed.
MovedLines(oldLines, newLines, starts, bad) {
    depthsBefore := IndentDepths(oldLines, starts)
    if !IsObject(depthsBefore)
        return []
    depthsAfter := IndentDepths(newLines, starts)
    if !IsObject(depthsAfter)
        return bad.Clone()
    movedLines := []
    for i, v in depthsBefore
        if (v != depthsAfter[i])
            movedLines.Push(i)
    return movedLines
}

; Block depth of each logical line as Jython reads it (-1: not a code line); 0 on an IndentationError.
IndentDepths(lines, starts) {
    depths := [], levels := [0]
    for i, line in lines {
        depths[i] := -1
        if (!starts[i] || !RegExMatch(line, "^([ \t]*)([^ \t\r])", m) || m2 = "#")
            continue
        column := PyColumn(m1)
        if (column > levels[levels.Length()])
            levels.Push(column)
        else {
            while (column < levels[levels.Length()])
                levels.Pop()
            if (column != levels[levels.Length()])
                return 0  ; unindent matches no outer level
        }
        depths[i] := levels.Length() - 1
    }
    return depths
}

; Column after this indentation, a tab reaching the next multiple of 8.
PyColumn(lead) {
    column := 0
    Loop, Parse, lead
        column := (A_LoopField = "`t") ? (column // 8 + 1) * 8 : column + 1
    return column
}

; "  name: lines 4, 9`n" for up to 8 scripts; their lines with spaces, or (moved) the lines that
; converting would move into another block.
ScriptList(items, moved) {
    s := ""
    for k, it in items {
        if (k > 8) {
            s .= "  ... and " (items.Length() - 8) " more script(s)`n"
            break
        }
        s .= "  " it.name ": " LineList(moved ? it.r.moved : it.r.bad) "`n"
    }
    return s
}

; Test mode: what the save guard would report for the open scripts (changes nothing).
GuardTest(hwnd) {
    op := NewOp(hwnd)
    if !IsObject(op)
        return op
    try {
        found := CollectIndentIssues(op, hwnd)
        if !found.Length()
            return "no lines indented with spaces in the open scripts"
        s := ""
        for _, it in found
            s .= "`n  " it.name ": " LineList(it.r.bad)
                . ((why := ConvertProblem(it.text, it.r, TextLength(op.vm, it.ed))) != "" ? "  (not converted: " why ")" : "")
        return found.Length() " script(s) with spaces:" s
    } finally {
        ReleaseOp(op)
    }
}

; Like FindEditor, but also inside tabs that aren't showing. maxDepth keeps it from walking
; deep into Vision windows (a script tab's editor is 6 levels below the tab).
FindAnyEditor(op, ac, maxDepth := 30) {
    i := Info(op.vm, ac)
    if !i
        return 0
    if (i.role = "text" && HasState(i, "editable") && HasState(i, "multiple line"))
        return ac
    if (maxDepth <= 0 || i.role = "tree" || i.role = "table" || i.role = "list")
        return 0
    Loop, % i.kids {
        c := Child(op, ac, A_Index - 1)
        if (c && (found := FindAnyEditor(op, c, maxDepth - 1)))
            return found
    }
    return 0
}

; --- Small helpers ----------------------------------------------------------------------------

Join(arr, sep := ", ") {
    s := ""
    for i, x in arr
        s .= (i > 1 ? sep : "") x
    return s
}

JoinLines(lines) {
    return Join(lines, "`n")
}

Repeat(s, n) {
    r := ""
    Loop, %n%
        r .= s
    return r
}

; Offset of the first character of line L (1-based) in the text made from these lines.
LineOffset(lines, L) {
    off := 0
    Loop, % L - 1
        off += StrLen(lines[A_Index]) + 1
    return off
}

; "line 4" / "lines 4, 9, 12, ... (15 lines)"
LineList(nums) {
    s := ""
    for j, n in nums {
        if (j > 6) {
            s .= ", ... (" nums.Length() " lines)"
            break
        }
        s .= (j > 1 ? ", " : "") n
    }
    return (nums.Length() = 1 ? "line " : "lines ") s
}

; Leading whitespace made visible: tab -> ">", space -> "." (ASCII: AHK v1 reads this file as ANSI).
ShowWs(line) {
    RegExMatch(line, "^[ \t]*", lead)
    return StrReplace(StrReplace(lead, "`t", ">"), " ", ".") SubStr(line, StrLen(lead) + 1, 30)
}

; --- Access Bridge helpers --------------------------------------------------------------------

; An "op" holds the VM id, the window's root context and every Java object fetched during one
; operation, so they can all be released together.
NewOp(hwnd) {
    ; A Designer started before the bridge was turned on doesn't answer through it.
    static restart := "ERR the Designer doesn't answer yet. If the Java Access Bridge was just turned on, close the Designer and open it again (needed once)."
    if !DllCall(JAB.isJavaWindow, "Ptr", hwnd, "Int")
        return BridgeEnabled() ? restart : "ERR the Java Access Bridge is off: restart Ignition Helper to turn it on"
    vm := 0, root := 0
    if !DllCall(JAB.getAccessibleContextFromHWND, "Ptr", hwnd, "Int*", vm, "Int64*", root, "Int")
        return restart
    return {hwnd: hwnd, vm: vm, root: root, acquired: [root]}
}

ReleaseOp(op) {
    for _, ac in op.acquired
        DllCall(JAB.releaseJavaObject, "Int", op.vm, "Int64", ac)
    op.acquired := []
}

Child(op, ac, index) {
    c := DllCall(JAB.getAccessibleChildFromContext, "Int", op.vm, "Int64", ac, "Int", index, "Int64")
    if c
        op.acquired.Push(c)
    return c
}

; AccessibleContextInfo layout (wchar_t strings): name[1024] @0, description[1024] @2048,
; role[256] @4096, role_en_US[256] @4608, states[256] @5120, states_en_US[256] @5632,
; then ints: indexInParent @6144, childrenCount @6148, x @6152, y @6156, width @6160, height @6164.
Info(vm, ac) {
    VarSetCapacity(b, 6200, 0)
    if !DllCall(JAB.getAccessibleContextInfo, "Int", vm, "Int64", ac, "Ptr", &b, "Int")
        return ""
    ; No length argument: read up to the terminating null (a length would pad with nulls).
    return { name: StrGet(&b + 0, "UTF-16")
           , role: StrGet(&b + 4608, "UTF-16")
           , states: "," StrGet(&b + 5632, "UTF-16") ","
           , kids: NumGet(b, 6148, "Int")
           , w: NumGet(b, 6160, "Int")
           , h: NumGet(b, 6164, "Int") }
}

HasState(info, state) {
    return IsObject(info) && InStr(info.states, "," state ",")
}

Focused(vm, ac) {
    return ac && HasState(Info(vm, ac), "focused")
}

WaitFocus(vm, ac, ms) {
    Loop, % ms // 20 {
        if Focused(vm, ac)
            return true
        Sleep, 20
    }
    return Focused(vm, ac)
}

; AccessibleTextInfo: int charCount @0, caretIndex @4, indexAtPoint @8.
TextLength(vm, ac) {
    VarSetCapacity(ti, 12, 0)
    if !DllCall(JAB.getAccessibleTextInfo, "Int", vm, "Int64", ac, "Ptr", &ti, "Int", 0, "Int", 0, "Int")
        return 0
    return NumGet(ti, 0, "Int")
}

Notify(msg) {
    if (SubStr(msg, 1, 3) = "ERR") {
        text := SubStr(msg, 5)
        ToolTip, Ignition Helper: %text%
        SetTimer, HideTip, % StrLen(text) > 60 ? -6000 : -2500
    }
}

HideTip() {
    ToolTip
}

; Hotkey copy only: ask any other running copy of Ignition Helper to exit (this one, or the
; AutoHotkey v2 variant: they register the same hotkeys), so the one started last wins.
; Test-mode runs never call this, so they leave the hotkey copy alone.
CloseOtherHotkeyCopies() {
    me := DllCall("GetCurrentProcessId")
    DetectHiddenWindows, On
    WinGet, ids, List, \ignition-helper.ahk - AutoHotkey ahk_class AutoHotkey
    Loop, %ids% {
        id := ids%A_Index%
        WinGet, pid, PID, ahk_id %id%
        if (pid != me)
            PostMessage, 0x0111, 65405,,, ahk_id %id%  ; the tray menu's Exit command
    }
    DetectHiddenWindows, Off
}

; Java "bin" folders that come with Ignition: every Designer runtime (the folder name is the Java
; version and changes when Ignition updates its Java), then the Designer Launcher's own JRE.
JavaBinDirs() {
    EnvGet, up, USERPROFILE
    dirs := []
    Loop, Files, %up%\.ignition\cache\resources\runtimes\*, D
        dirs.Push(A_LoopFileFullPath "\bin")
    dirs.Push("C:\Program Files\Inductive Automation\Designer Launcher\jre\bin")
    return dirs
}

FindJabswitch() {
    for _, d in JavaBinDirs()
        if FileExist(d "\jabswitch.exe")
            return d "\jabswitch.exe"
    return ""
}

; The Access Bridge is off by default. "jabswitch -enable" writes this per-user file, which makes
; Java apps load the bridge when they start.
BridgePropsFile() {
    EnvGet, up, USERPROFILE
    return up "\.accessibility.properties"
}

BridgeEnabled() {
    FileRead, props, % BridgePropsFile()
    return InStr(props, "AccessBridge")
}

; Hotkey copy only: if the bridge is off, offer to turn it on (once per start).
EnsureBridge() {
    if BridgeEnabled()
        return
    js := FindJabswitch()
    if (js = "") {
        MsgBox, 0x40030, Ignition Helper, The Java Access Bridge is off and jabswitch.exe wasn't found in the Designer's Java folders, so the hotkeys can't work yet.`n`nOpen the Designer once (it downloads its Java runtime), then start Ignition Helper again.
        return
    }
    MsgBox, 0x40024, Ignition Helper, Ignition Helper needs the Java Access Bridge, which is off by default.`n`nTurn it on now?`n`nThis runs:`n%js% -enable`n(only affects Java apps; "-disable" turns it off again)
    IfMsgBox, No
        return
    RunWait, "%js%" -enable,, Hide
    if BridgeEnabled()
        MsgBox, 0x40040, Ignition Helper, The Java Access Bridge is on.`n`nIf the Designer is open, close it and open it again so it picks this up. This is only needed this first time.
    else
        MsgBox, 0x40030, Ignition Helper, Turning on the Java Access Bridge didn't work. Try running this yourself:`n%js% -enable
}

JabInit() {
    ; Prefer the bridge DLL from a Designer runtime, fall back to the Designer Launcher's JRE.
    dll := ""
    for _, d in JavaBinDirs()
        if (dll = "" && FileExist(d "\windowsaccessbridge-64.dll"))
            dll := d "\windowsaccessbridge-64.dll"
    h := DllCall("LoadLibrary", "Str", dll, "Ptr")
    if !h {
        MsgBox, 16, Ignition Helper, Could not load the Java Access Bridge:`n%dll%
        ExitApp, 1
    }
    for _, n in ["Windows_run", "isJavaWindow", "getAccessibleContextFromHWND"
               , "getAccessibleContextInfo", "getAccessibleChildFromContext", "releaseJavaObject"
               , "requestFocus", "addAccessibleSelectionFromContext"
               , "clearAccessibleSelectionFromContext", "setTextContents", "getAccessibleTextInfo"
               , "getAccessibleContextWithFocus", "getAccessibleTextRange", "setCaretPosition"
               , "isSameObject"] {
        p := DllCall("GetProcAddress", "Ptr", h, "AStr", n, "Ptr")
        if !p {
            MsgBox, 16, Ignition Helper, Missing Access Bridge function: %n%
            ExitApp, 1
        }
        JAB[n] := p
    }
    DllCall(JAB.Windows_run)
    Sleep, 1000  ; the bridge needs the message loop to run before it can see any JVM
}
