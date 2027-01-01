/* Minimal QuickJS-NG script host for the pinned yt-dlp EJS provider.
 * No filesystem/network/native module API is exposed to JavaScript. */
#include <quickjs.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <signal.h>
#include <unistd.h>
#include <sys/prctl.h>
#include <time.h>

#define MAX_SCRIPT (16u * 1024u * 1024u)
#define MAX_MEMORY (160u * 1024u * 1024u)
#define MAX_SECONDS 15
#define MAX_OUTPUT (16u * 1024u * 1024u)
static size_t output_bytes;

static int interrupt(JSRuntime *rt, void *opaque) {
    (void)rt;
    struct timespec now;
    if (clock_gettime(CLOCK_MONOTONIC, &now) != 0) return 1;
    return now.tv_sec >= *(const time_t *)opaque;
}

static JSValue log_values(JSContext *ctx, int argc, JSValueConst *argv, FILE *out) {
    for (int i = 0; i < argc; ++i) {
        size_t length = 0;
        const char *s = JS_ToCStringLen(ctx, &length, argv[i]);
        if (!s) return JS_EXCEPTION;
        if (length >= MAX_OUTPUT || output_bytes > MAX_OUTPUT - length - 1) {
            JS_FreeCString(ctx, s);
            return JS_ThrowRangeError(ctx, "script output limit exceeded");
        }
        output_bytes += length + 1;
        if (i) fputc(' ', out);
        fwrite(s, 1, length, out);
        JS_FreeCString(ctx, s);
    }
    if (output_bytes >= MAX_OUTPUT) return JS_ThrowRangeError(ctx, "script output limit exceeded");
    ++output_bytes;
    fputc('\n', out);
    fflush(out);
    return JS_UNDEFINED;
}

static JSValue js_log(JSContext *ctx, JSValueConst self, int argc, JSValueConst *argv) {
    (void)self;
    return log_values(ctx, argc, argv, stdout);
}

static JSValue js_error(JSContext *ctx, JSValueConst self, int argc, JSValueConst *argv) {
    (void)self;
    return log_values(ctx, argc, argv, stderr);
}

static void report_exception(JSContext *ctx) {
    /* Never print JS error bodies, which may contain URLs or source code. */
    JSValue exception = JS_GetException(ctx);
    JS_FreeValue(ctx, exception);
    fputs("QuickJS script evaluation failed\n", stderr);
}

int main(int argc, char **argv) {
    if (argc == 2 && strcmp(argv[1], "--help") == 0) {
        puts("QuickJS-ng version 0.12.0");
        puts("VidLode restricted script host: --script file.js");
        return 0;
    }
    if (argc != 3 || strcmp(argv[1], "--script") != 0) return 2;
    /* Kill a child promptly if Android terminates its parent search process. */
    pid_t parent = getppid();
    if (prctl(PR_SET_PDEATHSIG, SIGKILL) != 0 || getppid() != parent) return 3;
    alarm(MAX_SECONDS + 2);
    FILE *f = fopen(argv[2], "rb");
    if (!f) return 4;
    if (fseek(f, 0, SEEK_END) != 0) { fclose(f); return 4; }
    long length = ftell(f);
    if (length < 0 || (unsigned long)length > MAX_SCRIPT || fseek(f, 0, SEEK_SET) != 0) {
        fclose(f); return 4;
    }
    char *code = malloc((size_t)length + 1);
    if (!code) { fclose(f); return 5; }
    if (fread(code, 1, (size_t)length, f) != (size_t)length) { fclose(f); free(code); return 4; }
    fclose(f); code[length] = '\0';
    JSRuntime *rt = JS_NewRuntime();
    if (!rt) { free(code); return 5; }
    JS_SetMemoryLimit(rt, MAX_MEMORY);
    JS_SetMaxStackSize(rt, 1024 * 1024);
    struct timespec now;
    if (clock_gettime(CLOCK_MONOTONIC, &now) != 0) { free(code); JS_FreeRuntime(rt); return 5; }
    time_t deadline = now.tv_sec + MAX_SECONDS;
    JS_SetInterruptHandler(rt, interrupt, &deadline);
    JSContext *ctx = JS_NewContext(rt);
    if (!ctx) { free(code); JS_FreeRuntime(rt); return 5; }
    JSValue global = JS_GetGlobalObject(ctx);
    JSValue console = JS_NewObject(ctx);
    JS_SetPropertyStr(ctx, console, "log", JS_NewCFunction(ctx, js_log, "log", 1));
    JS_SetPropertyStr(ctx, console, "error", JS_NewCFunction(ctx, js_error, "error", 1));
    JS_SetPropertyStr(ctx, global, "console", console);
    JS_SetPropertyStr(ctx, global, "print", JS_NewCFunction(ctx, js_log, "print", 1));
    JS_FreeValue(ctx, global);
    /* Only plain scripts; no module loader, quickjs-libc, subprocesses or OS bindings. */
    JSValue result = JS_Eval(ctx, code, (size_t)length, "ejs.js", JS_EVAL_TYPE_GLOBAL);
    free(code);
    int status = 0;
    if (JS_IsException(result)) { report_exception(ctx); status = 6; }
    JS_FreeValue(ctx, result);
    JSContext *job_ctx;
    while (!status && JS_IsJobPending(rt)) {
        if (interrupt(rt, &deadline)) { status = 7; break; }
        if (JS_ExecutePendingJob(rt, &job_ctx) < 0) { report_exception(job_ctx); status = 6; }
    }
    JS_FreeContext(ctx);
    JS_FreeRuntime(rt);
    return status;
}
