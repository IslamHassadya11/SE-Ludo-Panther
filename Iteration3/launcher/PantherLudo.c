/*
 * PantherLudo.exe: starts Panther Ludo on Windows with a double click and shows the panther icon in Explorer.
 * It runs PantherLudo-Iteration3.jar, which must be in the same folder, with the Java that is installed on the
 * computer (JAVA_HOME first, then the PATH). Java 21 or newer is needed, exactly as for the JAR itself.
 *
 * Build (MinGW-w64):
 *   x86_64-w64-mingw32-windres PantherLudo.rc -O coff -o PantherLudo.res
 *   x86_64-w64-mingw32-gcc -O2 -s -municode -mwindows PantherLudo.c PantherLudo.res -o ../PantherLudo.exe
 */
#include <windows.h>
#include <wchar.h>

#define JAR_NAME L"PantherLudo-Iteration3.jar"
#define TITLE L"Panther Ludo"
#define LONG_PATH 2048

/* Shows a message box with the game's title. */
static void tell(const wchar_t *text) {
    MessageBoxW(NULL, text, TITLE, MB_OK | MB_ICONINFORMATION);
}

/* Starts "<java> -jar <jar>" in the given folder; returns 1 and fills 'process' if it started. */
static int start(const wchar_t *java, const wchar_t *jar, const wchar_t *folder, PROCESS_INFORMATION *process) {
    wchar_t line[LONG_PATH * 2 + 32];
    STARTUPINFOW startup;
    ZeroMemory(&startup, sizeof startup);
    startup.cb = sizeof startup;
    swprintf(line, sizeof line / sizeof line[0], L"\"%ls\" -jar \"%ls\"", java, jar);
    return CreateProcessW(NULL, line, NULL, NULL, FALSE, 0, NULL, folder, &startup, process) ? 1 : 0;
}

int WINAPI wWinMain(HINSTANCE instance, HINSTANCE previous, PWSTR arguments, int show) {
    wchar_t folder[LONG_PATH], jar[LONG_PATH + 64], home[LONG_PATH], java[LONG_PATH + 32];
    PROCESS_INFORMATION process;
    DWORD exitCode = 0;
    int started = 0;
    (void) instance; (void) previous; (void) arguments; (void) show;

    /* The folder of this program: the JAR sits next to it, and the game keeps its data folder there. */
    if (GetModuleFileNameW(NULL, folder, LONG_PATH) == 0) {
        tell(L"Panther Ludo could not find its own folder.");
        return 1;
    }
    wchar_t *slash = wcsrchr(folder, L'\\');
    if (slash != NULL) {
        *slash = L'\0';
    }
    swprintf(jar, sizeof jar / sizeof jar[0], L"%ls\\%ls", folder, JAR_NAME);
    if (GetFileAttributesW(jar) == INVALID_FILE_ATTRIBUTES) {
        tell(JAR_NAME L" was not found.\n\nKeep it in the same folder as PantherLudo.exe.");
        return 1;
    }

    /* The Java of JAVA_HOME if there is one, otherwise the Java on the PATH. */
    DWORD length = GetEnvironmentVariableW(L"JAVA_HOME", home, LONG_PATH);
    if (length > 0 && length < LONG_PATH) {
        swprintf(java, sizeof java / sizeof java[0], L"%ls\\bin\\javaw.exe", home);
        if (GetFileAttributesW(java) != INVALID_FILE_ATTRIBUTES) {
            started = start(java, jar, folder, &process);
        }
    }
    if (!started) {
        started = start(L"javaw.exe", jar, folder, &process);
    }
    if (!started) {
        tell(L"Java was not found on this computer.\n\nPanther Ludo needs Java 21 or newer. Install it and start the game again.");
        return 1;
    }

    /* A Java that is too old ends at once with an error; then say why nothing opened. */
    if (WaitForSingleObject(process.hProcess, 5000) == WAIT_OBJECT_0
            && GetExitCodeProcess(process.hProcess, &exitCode) && exitCode != 0) {
        tell(L"Panther Ludo could not start.\n\nIt needs Java 21 or newer. Install it and start the game again.");
    }
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    return 0;
}
