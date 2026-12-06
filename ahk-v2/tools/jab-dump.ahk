; jab-dump.ahk (AutoHotkey v2) - dump the Java Access Bridge tree of every Java window to a file.
; Usage: AutoHotkey64.exe jab-dump.ahk <output.txt>
; Read-only: it only queries the tree, it never clicks, focuses or selects anything.
#Requires AutoHotkey v2.0 64-bit
#NoTrayIcon

out := A_Args.Length ? A_Args[1] : A_ScriptDir "\jab-dump.txt"
try FileDelete(out)

global MAX_LINES := 8000, MAX_CHILDREN := 150, MAX_COLLECTION_CHILDREN := 15
global lineCount := 0, buf := ""
global P := {}

; Prefer the bridge DLL from a Designer runtime (any version folder), fall back to the launcher's.
dll := ""
Loop Files EnvGet("USERPROFILE") "\.ignition\cache\resources\runtimes\*", "D"
    if (dll = "" && FileExist(A_LoopFileFullPath "\bin\windowsaccessbridge-64.dll"))
        dll := A_LoopFileFullPath "\bin\windowsaccessbridge-64.dll"
if (dll = "")
    dll := "C:\Program Files\Inductive Automation\Designer Launcher\jre\bin\windowsaccessbridge-64.dll"
hMod := DllCall("LoadLibrary", "Str", dll, "Ptr")
if !hMod {
    FileAppend("LoadLibrary failed: " dll " err=" A_LastError "`n", out, "UTF-8")
    ExitApp(1)
}
Emit("DLL: " dll)
for n in ["Windows_run", "isJavaWindow", "getAccessibleContextFromHWND", "getAccessibleContextInfo"
        , "getAccessibleChildFromContext", "releaseJavaObject", "getAccessibleKeyBindings"] {
    p := DllCall("GetProcAddress", "Ptr", hMod, "AStr", n, "Ptr")
    if !p
        throw Error("Missing export: " n)
    P.%n% := p
}
DllCall(P.Windows_run)
Sleep(1000)  ; the bridge needs the message loop to run before it sees any JVM

for exe in ["javaw.exe", "java.exe"] {
    for hwnd in WinGetList("ahk_exe " exe) {
        isJava := DllCall(P.isJavaWindow, "Ptr", hwnd, "Int")
        Emit("")
        Emit("=== WINDOW hwnd=" Format("0x{:X}", hwnd) " exe=" exe " class=" WinGetClass("ahk_id " hwnd)
            . " java=" isJava ' title="' WinGetTitle("ahk_id " hwnd) '"')
        if !isJava
            continue
        vm := 0, ac := 0
        if !DllCall(P.getAccessibleContextFromHWND, "Ptr", hwnd, "Int*", &vm, "Int64*", &ac, "Int") {
            Emit("  (getAccessibleContextFromHWND failed)")
            continue
        }
        Dump(vm, ac, 1, "")
    }
}

FileAppend(buf, out, "UTF-8")
ExitApp(0)

Dump(vm, ac, depth, path) {
    if (lineCount >= MAX_LINES)
        return
    info := Buffer(6200, 0)
    if !DllCall(P.getAccessibleContextInfo, "Int", vm, "Int64", ac, "Ptr", info, "Int") {
        Emit(Indent(depth) "(getAccessibleContextInfo failed)")
        return
    }
    name   := StrGet(info.Ptr, "UTF-16")
    desc   := StrGet(info.Ptr + 2048, "UTF-16")
    role   := StrGet(info.Ptr + 4608, "UTF-16")   ; role_en_US
    states := StrGet(info.Ptr + 5632, "UTF-16")   ; states_en_US
    idx    := NumGet(info, 6144, "Int")
    kids   := NumGet(info, 6148, "Int")
    x := NumGet(info, 6152, "Int"), y := NumGet(info, 6156, "Int")
    w := NumGet(info, 6160, "Int"), h := NumGet(info, 6164, "Int")
    hasAct := NumGet(info, 6172, "Int"), hasSel := NumGet(info, 6176, "Int")
    here := path "/" idx
    Emit(Indent(depth) "[" role '] "' name '"'
        . (desc != "" ? ' desc="' desc '"' : "")
        . " kids=" kids " path=" here
        . " states={" states "}"
        . (hasSel ? " SELECTION" : "") . (hasAct ? " ACTION" : "")
        . " rect=" x "," y "," w "x" h
        . (InStr(role, "menu") || role = "check box" || role = "radio button" ? KeyBindings(vm, ac) : ""))
    limit := (role = "tree" || role = "list" || role = "table") ? MAX_COLLECTION_CHILDREN : MAX_CHILDREN
    n := Min(kids, limit)
    Loop n {
        child := DllCall(P.getAccessibleChildFromContext, "Int", vm, "Int64", ac, "Int", A_Index - 1, "Int64")
        if !child
            continue
        Dump(vm, child, depth + 1, here)
        DllCall(P.releaseJavaObject, "Int", vm, "Int64", child)
    }
    if (kids > n)
        Emit(Indent(depth + 1) "... " (kids - n) " more children not shown")
}

; Keyboard shortcuts of a menu item. AccessibleKeyBindings: int count @0, then up to 10 x
; {jchar character @+0; jint modifiers @+4} (8 bytes each) starting @4.
; Modifiers are Java InputEvent masks: 1 Shift, 2 Ctrl, 4 Meta, 8 Alt; 256 = F-key, 512 = control code.
KeyBindings(vm, ac) {
    kb := Buffer(96, 0)
    if !DllCall(P.getAccessibleKeyBindings, "Int", vm, "Int64", ac, "Ptr", kb, "Int")
        return ""
    s := ""
    Loop Min(NumGet(kb, 0, "Int"), 10) {
        ch := NumGet(kb, 4 + 8 * (A_Index - 1), "UShort")
        mods := NumGet(kb, 8 + 8 * (A_Index - 1), "Int")
        k := (mods & 2 ? "Ctrl+" : "") (mods & 8 ? "Alt+" : "") (mods & 1 ? "Shift+" : "") (mods & 4 ? "Meta+" : "")
        k .= (mods & 256) ? "F" ch : (ch >= 32 ? Chr(ch) : Format("0x{:X}", ch))
        s .= (s = "" ? "" : " ") k
    }
    return s = "" ? "" : " KEYS={" s "}"
}

Emit(s) {
    global buf, lineCount
    buf .= s "`n"
    lineCount++
}

Indent(d) {
    s := ""
    Loop d
        s .= "  "
    return s
}
