; jab-dump.ahk - dump the Java Access Bridge tree of every Java window to a text file.
; Usage: AutoHotkeyU64.exe jab-dump.ahk <output.txt>
; Read-only: it only queries the tree, it never clicks, focuses or selects anything.
#NoEnv
#NoTrayIcon
SetBatchLines, -1

out := A_Args[1]
if (out = "")
    out := A_ScriptDir "\jab-dump.txt"
FileDelete, %out%

global MAX_LINES := 8000, MAX_CHILDREN := 150, MAX_COLLECTION_CHILDREN := 15
global lineCount := 0, buf := ""

; Prefer the bridge DLL from a Designer runtime (any version folder), fall back to the launcher's.
EnvGet, up, USERPROFILE
dll := ""
Loop, Files, %up%\.ignition\cache\resources\runtimes\*, D
    if (dll = "" && FileExist(A_LoopFileFullPath "\bin\windowsaccessbridge-64.dll"))
        dll := A_LoopFileFullPath "\bin\windowsaccessbridge-64.dll"
if (dll = "")
    dll := "C:\Program Files\Inductive Automation\Designer Launcher\jre\bin\windowsaccessbridge-64.dll"
hMod := DllCall("LoadLibrary", "Str", dll, "Ptr")
if !hMod {
    FileAppend, % "LoadLibrary failed: " dll " err=" A_LastError "`n", %out%, UTF-8
    ExitApp, 1
}
Emit("DLL: " dll)

global pIsJava := Proc(hMod, "isJavaWindow")
global pCtxFromHwnd := Proc(hMod, "getAccessibleContextFromHWND")
global pInfo := Proc(hMod, "getAccessibleContextInfo")
global pChild := Proc(hMod, "getAccessibleChildFromContext")
global pRelease := Proc(hMod, "releaseJavaObject")
global pKeys := Proc(hMod, "getAccessibleKeyBindings")

DllCall(Proc(hMod, "Windows_run"))
Sleep, 1000  ; the bridge needs the message loop to run before it sees any JVM

DetectHiddenWindows, Off
for _, exe in ["javaw.exe", "java.exe"] {
    WinGet, ids, List, ahk_exe %exe%
    Loop, %ids% {
        hwnd := ids%A_Index%
        WinGetTitle, title, ahk_id %hwnd%
        WinGetClass, cls, ahk_id %hwnd%
        isJava := DllCall(pIsJava, "Ptr", hwnd, "Int")
        Emit("")
        Emit("=== WINDOW hwnd=" Format("0x{:X}", hwnd) " exe=" exe " class=" cls " java=" isJava " title=""" title """")
        if !isJava
            continue
        vm := 0, ac := 0
        if !DllCall(pCtxFromHwnd, "Ptr", hwnd, "Int*", vm, "Int64*", ac, "Int") {
            Emit("  (getAccessibleContextFromHWND failed)")
            continue
        }
        Dump(vm, ac, 1, "")
    }
}

FileAppend, %buf%, %out%, UTF-8
ExitApp, 0

Dump(vm, ac, depth, path) {
    if (lineCount >= MAX_LINES)
        return
    VarSetCapacity(info, 6200, 0)
    if !DllCall(pInfo, "Int", vm, "Int64", ac, "Ptr", &info, "Int") {
        Emit(Indent(depth) "(getAccessibleContextInfo failed)")
        return
    }
    ; no length argument: in AHK v1.1.37 a length pads the string with nulls
    name   := StrGet(&info + 0, "UTF-16")
    desc   := StrGet(&info + 2048, "UTF-16")
    role   := StrGet(&info + 4608, "UTF-16")   ; role_en_US
    states := StrGet(&info + 5632, "UTF-16")   ; states_en_US
    idx    := NumGet(info, 6144, "Int")
    kids   := NumGet(info, 6148, "Int")
    x := NumGet(info, 6152, "Int"), y := NumGet(info, 6156, "Int")
    w := NumGet(info, 6160, "Int"), h := NumGet(info, 6164, "Int")
    hasSel := NumGet(info, 6176, "Int")
    hasAct := NumGet(info, 6172, "Int")
    here := path "/" idx
    Emit(Indent(depth) "[" role "] """ name """"
        . (desc != "" ? " desc=""" desc """" : "")
        . " kids=" kids " path=" here
        . " states={" states "}"
        . (hasSel ? " SELECTION" : "") . (hasAct ? " ACTION" : "")
        . " rect=" x "," y "," w "x" h
        . (InStr(role, "menu") || role = "check box" || role = "radio button" ? KeyBindings(vm, ac) : ""))
    limit := (role = "tree" || role = "list" || role = "table") ? MAX_COLLECTION_CHILDREN : MAX_CHILDREN
    n := kids < limit ? kids : limit
    Loop, %n% {
        child := DllCall(pChild, "Int", vm, "Int64", ac, "Int", A_Index - 1, "Int64")
        if (child = 0)
            continue
        Dump(vm, child, depth + 1, here)
        DllCall(pRelease, "Int", vm, "Int64", child)
    }
    if (kids > n)
        Emit(Indent(depth + 1) "... " (kids - n) " more children not shown")
}

; Keyboard shortcuts of a menu item. AccessibleKeyBindings: int count @0, then up to 10 x
; {jchar character @+0; jint modifiers @+4} (8 bytes each) starting @4.
; Modifiers are Java InputEvent masks: 1 Shift, 2 Ctrl, 4 Meta, 8 Alt; 256 = F-key, 512 = control code.
KeyBindings(vm, ac) {
    VarSetCapacity(kb, 96, 0)
    if !DllCall(pKeys, "Int", vm, "Int64", ac, "Ptr", &kb, "Int")
        return ""
    n := NumGet(kb, 0, "Int"), s := ""
    Loop, % (n > 10 ? 10 : n) {
        ch := NumGet(kb, 4 + 8 * (A_Index - 1), "UShort")
        mods := NumGet(kb, 8 + 8 * (A_Index - 1), "Int")
        k := (mods & 2 ? "Ctrl+" : "") (mods & 8 ? "Alt+" : "") (mods & 1 ? "Shift+" : "") (mods & 4 ? "Meta+" : "")
        k .= (mods & 256) ? "F" ch : (ch >= 32 ? Chr(ch) : Format("0x{:X}", ch))
        s .= (s = "" ? "" : " ") k
    }
    return s = "" ? "" : " KEYS={" s "}"
}

Emit(s) {
    buf .= s "`n"
    lineCount++
}

Indent(d) {
    s := ""
    Loop, %d%
        s .= "  "
    return s
}

Proc(hMod, name) {
    p := DllCall("GetProcAddress", "Ptr", hMod, "AStr", name, "Ptr")
    if !p
        throw Exception("Missing export: " name)
    return p
}
