#define COBJMACROS
#define CINTERFACE
#define WIN32_LEAN_AND_MEAN
#include <initguid.h>
#include <windows.h>
#include <mmdeviceapi.h>
#include <audioclient.h>
#include <objidl.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <string.h>
#include <io.h>
#include <fcntl.h>

#ifndef AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM
#define AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM 0x80000000
#endif
#ifndef AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY
#define AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY 0x08000000
#endif

static const GUID CLSID_MMDeviceEnumerator_A = {0xbcde0395,0xe52f,0x467c,{0x8e,0x3d,0xc4,0x57,0x92,0x91,0x69,0x2e}};
static const GUID IID_IMMDeviceEnumerator_A   = {0xa95664d2,0x9614,0x4f35,{0xa7,0x46,0xde,0x8d,0xb6,0x36,0x17,0xe6}};
static const GUID IID_IAudioClient_A          = {0x1cb9ad4c,0xdbfa,0x4c32,{0xb1,0x78,0xc2,0xf5,0x68,0xa7,0x03,0xb2}};
static const GUID IID_IAudioCaptureClient_A   = {0xc8adbd64,0xe71e,0x48a0,{0xa4,0xde,0x18,0x5c,0x39,0x5c,0xd3,0x17}};
static const GUID IID_IUnknown_A              = {0x00000000,0x0000,0x0000,{0xc0,0x00,0x00,0x00,0x00,0x00,0x00,0x46}};
static const GUID KSDATAFORMAT_SUBTYPE_IEEE_FLOAT_A = {0x00000003,0x0000,0x0010,{0x80,0x00,0x00,0xaa,0x00,0x38,0x9b,0x71}};

typedef enum {
    AETHER_ACT_DEFAULT = 0,
    AETHER_ACT_PROCESS_LOOPBACK = 1
} AETHER_ACT_TYPE;

typedef enum {
    AETHER_PLM_INCLUDE_TREE = 0
} AETHER_PLM;

typedef struct {
    DWORD TargetProcessId;
    AETHER_PLM ProcessLoopbackMode;
} AETHER_PROCESS_LOOPBACK_PARAMS;

typedef struct {
    AETHER_ACT_TYPE ActivationType;
    AETHER_PROCESS_LOOPBACK_PARAMS ProcessLoopbackParams;
} AETHER_ACTIVATION_PARAMS;

typedef HRESULT (WINAPI *PFN_ActivateAudioInterfaceAsync)(
    LPCWSTR deviceInterfacePath,
    REFIID riid,
    PROPVARIANT *activationParams,
    IUnknown *completionHandler,
    IUnknown **activationOperation);

typedef struct {
    void *lpVtbl;
    LONG refCount;
    HANDLE event;
    HRESULT activateResult;
    IAudioClient *client;
} CompletionHandler;

typedef struct {
    HRESULT (STDMETHODCALLTYPE *QueryInterface)(CompletionHandler *, REFIID, void **);
    ULONG   (STDMETHODCALLTYPE *AddRef)(CompletionHandler *);
    ULONG   (STDMETHODCALLTYPE *Release)(CompletionHandler *);
    HRESULT (STDMETHODCALLTYPE *ActivateCompleted)(CompletionHandler *, IUnknown *);
} CompletionHandlerVtbl;

static const GUID IID_IActivateAudioInterfaceCompletionHandler_A =
    {0x41d949ab,0x9862,0x444a,{0x80,0xf6,0xc2,0x61,0x33,0x4d,0xa5,0xeb}};
static const GUID IID_IAgileObject_A =
    {0x94ea2b94,0xe9cc,0x49e0,{0xc0,0xff,0xee,0x64,0xca,0x8f,0x5b,0x90}};

typedef struct IAsyncOpVtbl {
    HRESULT (STDMETHODCALLTYPE *QueryInterface)(IUnknown *, REFIID, void **);
    ULONG   (STDMETHODCALLTYPE *AddRef)(IUnknown *);
    ULONG   (STDMETHODCALLTYPE *Release)(IUnknown *);
    HRESULT (STDMETHODCALLTYPE *GetActivateResult)(IUnknown *, HRESULT *, IUnknown **);
} IAsyncOpVtbl;

static HRESULT STDMETHODCALLTYPE ch_QueryInterface(CompletionHandler *self, REFIID riid, void **ppv) {
    if (!ppv) return E_POINTER;
    if (IsEqualIID(riid, &IID_IUnknown_A) ||
        IsEqualIID(riid, &IID_IActivateAudioInterfaceCompletionHandler_A) ||
        IsEqualIID(riid, &IID_IAgileObject_A)) {
        *ppv = self;
        InterlockedIncrement(&self->refCount);
        return S_OK;
    }
    *ppv = NULL;
    return E_NOINTERFACE;
}

static ULONG STDMETHODCALLTYPE ch_AddRef(CompletionHandler *self) {
    return (ULONG)InterlockedIncrement(&self->refCount);
}

static ULONG STDMETHODCALLTYPE ch_Release(CompletionHandler *self) {
    LONG r = InterlockedDecrement(&self->refCount);
    if (r == 0) free(self);
    return (ULONG)r;
}

static HRESULT STDMETHODCALLTYPE ch_ActivateCompleted(CompletionHandler *self, IUnknown *op) {
    IUnknown *punk = NULL;
    HRESULT hrActivate = E_FAIL;
    if (op) {
        IAsyncOpVtbl *vt = *(IAsyncOpVtbl **)op;
        HRESULT hr = vt->GetActivateResult(op, &hrActivate, &punk);
        if (SUCCEEDED(hr) && SUCCEEDED(hrActivate) && punk) {
            punk->lpVtbl->QueryInterface(punk, &IID_IAudioClient_A, (void **)&self->client);
            punk->lpVtbl->Release(punk);
        }
    }
    self->activateResult = hrActivate;
    SetEvent(self->event);
    return S_OK;
}

static CompletionHandlerVtbl g_chVtbl = {
    ch_QueryInterface, ch_AddRef, ch_Release, ch_ActivateCompleted
};

static IAudioClient *tryProcessLoopback(DWORD pid) {
    HMODULE hMm = LoadLibraryW(L"Mmdevapi.dll");
    if (!hMm) return NULL;
    PFN_ActivateAudioInterfaceAsync pActivate =
        (PFN_ActivateAudioInterfaceAsync)(void *)GetProcAddress(hMm, "ActivateAudioInterfaceAsync");
    if (!pActivate) {
        FreeLibrary(hMm);
        return NULL;
    }
    CompletionHandler *ch = (CompletionHandler *)calloc(1, sizeof(CompletionHandler));
    if (!ch) { FreeLibrary(hMm); return NULL; }
    ch->lpVtbl = &g_chVtbl;
    ch->refCount = 1;
    ch->event = CreateEventW(NULL, FALSE, FALSE, NULL);
    ch->activateResult = E_FAIL;

    AETHER_ACTIVATION_PARAMS params;
    ZeroMemory(&params, sizeof(params));
    params.ActivationType = AETHER_ACT_PROCESS_LOOPBACK;
    params.ProcessLoopbackParams.TargetProcessId = pid;
    params.ProcessLoopbackParams.ProcessLoopbackMode = AETHER_PLM_INCLUDE_TREE;

    PROPVARIANT prop;
    ZeroMemory(&prop, sizeof(prop));
    prop.vt = VT_BLOB;
    prop.blob.cbSize = sizeof(params);
    prop.blob.pBlobData = (BYTE *)&params;

    IUnknown *asyncOp = NULL;
    HRESULT hr = pActivate(L"VAD\\Process_Loopback", &IID_IAudioClient_A, &prop, (IUnknown *)ch, &asyncOp);
    IAudioClient *client = NULL;
    if (SUCCEEDED(hr)) {
        WaitForSingleObject(ch->event, 3000);
        if (SUCCEEDED(ch->activateResult)) {
            client = ch->client;
            if (client) IAudioClient_AddRef(client);
        }
    }
    if (asyncOp) asyncOp->lpVtbl->Release(asyncOp);
    if (ch->client) IAudioClient_Release(ch->client);
    CloseHandle(ch->event);
    ch_Release(ch);
    FreeLibrary(hMm);
    return client;
}

static int16_t clamp16(int32_t v) {
    if (v > 32767) return 32767;
    if (v < -32768) return -32768;
    return (int16_t)v;
}

static int isFloatFormat(const WAVEFORMATEX *wf) {
    if (wf->wFormatTag == WAVE_FORMAT_IEEE_FLOAT) return 1;
    if (wf->wFormatTag == WAVE_FORMAT_EXTENSIBLE && wf->cbSize >= 22) {
        const WAVEFORMATEXTENSIBLE *ext = (const WAVEFORMATEXTENSIBLE *)wf;
        return IsEqualGUID(&ext->SubFormat, &KSDATAFORMAT_SUBTYPE_IEEE_FLOAT_A);
    }
    return 0;
}

int main(int argc, char **argv) {
    DWORD targetPid = 0;
    for (int i = 1; i + 1 < argc; i++) {
        if (strcmp(argv[i], "--pid") == 0) {
            targetPid = (DWORD)strtoul(argv[i + 1], NULL, 10);
        }
    }

    _setmode(_fileno(stdout), _O_BINARY);
    CoInitializeEx(NULL, COINIT_MULTITHREADED);

    IAudioClient *audioClient = NULL;
    IMMDeviceEnumerator *enumerator = NULL;
    IMMDevice *device = NULL;
    WAVEFORMATEX *mixFmt = NULL;
    int usingProcessLoopback = 0;

    WAVEFORMATEX targetFmt;
    ZeroMemory(&targetFmt, sizeof(targetFmt));
    targetFmt.wFormatTag = WAVE_FORMAT_PCM;
    targetFmt.nChannels = 2;
    targetFmt.nSamplesPerSec = 48000;
    targetFmt.wBitsPerSample = 16;
    targetFmt.nBlockAlign = 4;
    targetFmt.nAvgBytesPerSec = 48000 * 4;

    if (targetPid != 0) {
        audioClient = tryProcessLoopback(targetPid);
        if (audioClient) {
            HRESULT hrInit = IAudioClient_Initialize(
                audioClient,
                AUDCLNT_SHAREMODE_SHARED,
                AUDCLNT_STREAMFLAGS_LOOPBACK | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY,
                400000,
                0,
                &targetFmt,
                NULL);
            if (SUCCEEDED(hrInit)) {
                usingProcessLoopback = 1;
            } else {
                IAudioClient_Release(audioClient);
                audioClient = NULL;
            }
        }
    }

    if (!audioClient) {
        HRESULT hr = CoCreateInstance(&CLSID_MMDeviceEnumerator_A, NULL, CLSCTX_ALL,
                                      &IID_IMMDeviceEnumerator_A, (void **)&enumerator);
        if (FAILED(hr) || !enumerator) return 2;
        hr = IMMDeviceEnumerator_GetDefaultAudioEndpoint(enumerator, eRender, eConsole, &device);
        if (FAILED(hr) || !device) return 3;
        hr = IMMDevice_Activate(device, &IID_IAudioClient_A, CLSCTX_ALL, NULL, (void **)&audioClient);
        if (FAILED(hr) || !audioClient) return 4;

        HRESULT hrInit = IAudioClient_Initialize(
            audioClient,
            AUDCLNT_SHAREMODE_SHARED,
            AUDCLNT_STREAMFLAGS_LOOPBACK | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY,
            400000,
            0,
            &targetFmt,
            NULL);
        if (FAILED(hrInit)) {
            if (FAILED(IAudioClient_GetMixFormat(audioClient, &mixFmt)) || !mixFmt) return 5;
            hrInit = IAudioClient_Initialize(
                audioClient,
                AUDCLNT_SHAREMODE_SHARED,
                AUDCLNT_STREAMFLAGS_LOOPBACK,
                400000,
                0,
                mixFmt,
                NULL);
            if (FAILED(hrInit)) return 6;
        }
    }

    const WAVEFORMATEX *activeFmt = mixFmt ? mixFmt : &targetFmt;
    int floatSrc = isFloatFormat(activeFmt);
    int srcCh = activeFmt->nChannels;
    int srcBits = activeFmt->wBitsPerSample;
    uint32_t sampleRate = activeFmt->nSamplesPerSec;

    IAudioCaptureClient *captureClient = NULL;
    if (FAILED(IAudioClient_GetService(audioClient, &IID_IAudioCaptureClient_A, (void **)&captureClient))) {
        return 7;
    }
    if (FAILED(IAudioClient_Start(audioClient))) return 8;

    fprintf(stderr, "AETHER_WASAPI mode=%s rate=%lu ch=%d bits=%d\n",
            usingProcessLoopback ? "process" : "system",
            (unsigned long)sampleRate, srcCh, srcBits);
    fflush(stderr);

    LARGE_INTEGER freq, startTick;
    QueryPerformanceFrequency(&freq);
    QueryPerformanceCounter(&startTick);
    uint64_t framesWritten = 0;

    uint8_t silenceBuf[480 * 4];
    memset(silenceBuf, 0, sizeof(silenceBuf));

    int16_t *outBuf = (int16_t *)malloc(65536 * sizeof(int16_t));
    for (;;) {
        UINT32 packetLength = 0;
        if (FAILED(IAudioCaptureClient_GetNextPacketSize(captureClient, &packetLength))) break;

        if (packetLength == 0) {
            LARGE_INTEGER now;
            QueryPerformanceCounter(&now);
            double elapsedSec = (double)(now.QuadPart - startTick.QuadPart) / (double)freq.QuadPart;
            uint64_t targetFrames = (uint64_t)(elapsedSec * (double)sampleRate);
            if (targetFrames > framesWritten + (sampleRate / 100)) {
                uint64_t deficit = targetFrames - framesWritten;
                while (deficit > 0) {
                    size_t chunk = deficit > 480 ? 480 : (size_t)deficit;
                    if (fwrite(silenceBuf, 4, chunk, stdout) != chunk) goto done;
                    framesWritten += chunk;
                    deficit -= chunk;
                }
                fflush(stdout);
            }
            Sleep(5);
            continue;
        }

        while (packetLength > 0) {
            BYTE *data = NULL;
            UINT32 numFrames = 0;
            DWORD flags = 0;
            if (FAILED(IAudioCaptureClient_GetBuffer(captureClient, &data, &numFrames, &flags, NULL, NULL))) break;

            size_t totalFrames = numFrames;
            if (totalFrames > 32768) totalFrames = 32768;

            if (flags & AUDCLNT_BUFFERFLAGS_SILENT) {
                memset(outBuf, 0, totalFrames * 2 * sizeof(int16_t));
            } else if (!mixFmt && srcCh == 2 && srcBits == 16 && !floatSrc) {
                memcpy(outBuf, data, totalFrames * 4);
            } else if (floatSrc) {
                const float *f = (const float *)data;
                for (size_t i = 0; i < totalFrames; i++) {
                    float l = srcCh >= 1 ? f[i * srcCh] : 0.0f;
                    float r = srcCh >= 2 ? f[i * srcCh + 1] : l;
                    outBuf[i * 2]     = clamp16((int32_t)(l * 32767.0f));
                    outBuf[i * 2 + 1] = clamp16((int32_t)(r * 32767.0f));
                }
            } else if (srcBits == 16) {
                const int16_t *p = (const int16_t *)data;
                for (size_t i = 0; i < totalFrames; i++) {
                    int16_t l = srcCh >= 1 ? p[i * srcCh] : 0;
                    int16_t r = srcCh >= 2 ? p[i * srcCh + 1] : l;
                    outBuf[i * 2] = l;
                    outBuf[i * 2 + 1] = r;
                }
            } else {
                memset(outBuf, 0, totalFrames * 2 * sizeof(int16_t));
            }

            if (fwrite(outBuf, 4, totalFrames, stdout) != totalFrames) {
                IAudioCaptureClient_ReleaseBuffer(captureClient, numFrames);
                goto done;
            }
            framesWritten += totalFrames;
            fflush(stdout);

            IAudioCaptureClient_ReleaseBuffer(captureClient, numFrames);
            if (FAILED(IAudioCaptureClient_GetNextPacketSize(captureClient, &packetLength))) break;
        }
    }

done:
    free(outBuf);
    IAudioClient_Stop(audioClient);
    IAudioCaptureClient_Release(captureClient);
    if (mixFmt) CoTaskMemFree(mixFmt);
    IAudioClient_Release(audioClient);
    if (device) IMMDevice_Release(device);
    if (enumerator) IMMDeviceEnumerator_Release(enumerator);
    CoUninitialize();
    return 0;
}
