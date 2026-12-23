// JNI wrapper around WasmRunner.c (shared with the iOS app).
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "WasmRunner.h"

// int nativeRun(byte[] wasm, String hostDir, int stdinFd, int stdoutFd, int stderrFd, int stackBytes,
//               String[] errorOut, int[] exitOut)
JNIEXPORT jint JNICALL
Java_com_atharv_kodex_NativeWasm_nativeRun(JNIEnv *env, jclass clazz, jbyteArray wasm, jstring hostDir,
                                           jint inFd, jint outFd, jint errFd, jint stackBytes,
                                           jobjectArray errorOut, jintArray exitOut) {
    (void)clazz;
    jsize size = (*env)->GetArrayLength(env, wasm);
    jbyte *bytes = (*env)->GetByteArrayElements(env, wasm, NULL);
    const char *dir = (*env)->GetStringUTFChars(env, hostDir, NULL);
    char error[1024];
    error[0] = '\0';
    int exit_code = -1;

    int status = atharv_wasm_run((const uint8_t *)bytes, (size_t)size, dir, inFd, outFd, errFd,
                                 (uint32_t)stackBytes, error, sizeof error, &exit_code);

    (*env)->ReleaseStringUTFChars(env, hostDir, dir);
    (*env)->ReleaseByteArrayElements(env, wasm, bytes, JNI_ABORT);
    jstring message = (*env)->NewStringUTF(env, error);
    (*env)->SetObjectArrayElement(env, errorOut, 0, message);
    (*env)->SetIntArrayRegion(env, exitOut, 0, 1, &exit_code);
    return status;
}

JNIEXPORT void JNICALL
Java_com_atharv_kodex_NativeWasm_nativeStop(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
    atharv_wasm_request_stop();
}
