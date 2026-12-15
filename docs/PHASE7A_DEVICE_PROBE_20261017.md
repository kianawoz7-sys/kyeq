# Phase 7A — Infinix / DC07 Pro capability probe

17 October 2026, 13:31 WIB. **USB permission, descriptor access and native usbfs ioctl validation succeeded in the ordinary app process. Rootless streaming and 44.1 kHz clock support remain unproven.** Clock reads returned EBUSY while the Android kernel audio driver owned the audio interfaces. No takeover or streaming was attempted.

## Device and execution

- Phone: Infinix X6739, Android 14 / API 34, build `250610V824`.
- DAC: iBasso DC07 Pro, VID:PID **2fc6:f0b7**, active configuration 1, `/dev/bus/usb/002/002`.
- Separate application: `dev.kyeq.usbprobe`, version `0.7.0-probe`; the user approved the actual Android USB permission dialog.
- App UID **10335**, process **18449**. No root, permission bypass, AudioManager preferred-mixer call or main kyEQ service was used.
- APK SHA-256: `72959336D05D3F6A70C5D71E094DFD7448AB2B0325596BB3CD49924B55055A5C`.
- One read-only capability probe completed. Connection opened and closed successfully. No repeat stress loop was run.

Evidence: [complete JSON](evidence/phase7a-20261017/direct-usb-probe.json), [raw descriptors](evidence/phase7a-20261017/descriptors.bin), [host-side verification](evidence/phase7a-20261017/verification.json). Raw ADB captures remain under `D:/kyEQ-build/phase7a/evidence/20261017-133132` and `20261017-device-probe`; unrelated installed-app inventory and DAC serial were not copied into the repository.

## Actual descriptor topology

343 descriptor bytes were retrieved; the binary exactly matches `rawDescriptorsHex`. Parser warnings: none. Negotiated speed code **3**, USB high speed.

| Interface / alternate | Actual description |
|---|---|
| 0 / 0 | UAC2 AudioControl; currently `snd-usb-audio` |
| 1 / 0 | UAC2 AudioStreaming, zero endpoints |
| 1 / 1 | Stereo Type I PCM, 2-byte subslot, 16-bit resolution |
| 1 / 2 | Stereo Type I PCM, 3-byte subslot, 24-bit resolution |
| 1 / 3 | Stereo Type I PCM, 4-byte subslot, 32-bit resolution |
| 1 / 4 | Stereo Type I, 4-byte subslot / 32-bit, format bitmap `0x80000000`; **not classified as PCM** |
| 2 / 0 | HID, interrupt endpoints `0x86` IN / `0x05` OUT; current driver `usbfs`, left untouched |

AudioStreaming interface 1 is also owned by `snd-usb-audio`. All four nonzero audio alternates advertise:

- **0x01 OUT**: isochronous asynchronous data (`bmAttributes=0x05`), maximum payload 776 bytes, `bInterval=1`.
- **0x81 IN**: explicit isochronous feedback (`bmAttributes=0x11`), maximum payload 4 bytes, `bInterval=4`.

At the observed high speed, the OUT service interval is 125 microseconds; the feedback service interval is 1 ms. A 44,100 Hz / stereo / 16-bit stream needs 176,400 PCM bytes/s, averaging 22.05 bytes per OUT interval, below the advertised packet capacity. This is only a **descriptor bandwidth check**, not evidence of valid scheduling or device acceptance.

The PCM alternates link terminal 1 to **clock source 5 on AudioControl interface 0**. Output terminal 4 also references clock 5. No selector/multiplier was present in the parsed clock topology.

## Clock reads: ownership boundary

Clock source descriptor: `bmAttributes=3`, `bmControls=7`. The frequency control advertises read/write and validity advertises read access, but no write was attempted.

| Read | wValue | wIndex | Length | Result |
|---|---|---|---|---|
| Sampling frequency GET_CUR | 0x0100 | 0x0500 | 4 | -1, errno **16 / EBUSY** |
| Clock validity GET_CUR | 0x0200 | 0x0500 | 1 | -1, errno **16 / EBUSY** |
| Sampling frequency GET_RANGE header | 0x0100 | 0x0500 | 2 | -1, errno **16 / EBUSY** |

Thus current rate, validity and frequency ranges are **unknown**, including support for 44.1/48/96 kHz through this clock. EBUSY with `snd-usb-audio` bound is consistent with the Linux usbfs interface-ownership check, not a DAC rejection of those rates. The probe deliberately does not force-claim or detach the driver to bypass this boundary. An additional shell read of `/proc/asound/card1/stream0` was denied; no attempt was made to elevate privileges.

## Rootless usbfs result

- GET_CAPABILITIES: success, mask **509 / 0x1fd**. This mask does not establish successful isochronous streaming.
- GET_SPEED: success, code 3.
- GETDRIVER: successful for interfaces 0, 1 and 2, as listed above.
- Deliberately invalid ISO SUBMITURB: **-1 / EINVAL (22)** in UID 10335. The request had an unsupported flag, zero packets and no payload. This demonstrates that ioctl validation was reached; **no valid URB was submitted**.
- JSON classification: `VALIDATION_REACHED_NOT_STREAMING_PROOF`.

The app-permission/native-fd route is viable for further investigation. Claims that this firmware permits driver takeover, valid ISO submission, sustained streaming or complete sample preservation are still unsupported.

## Cleanup and regression boundary

- `connectionOpened=true`, `connectionClosed=true`; no reported connection/probe error.
- After completion, the app's `/proc/18449/fd` listing contained **zero USB device fds**.
- Audioserver PID stayed **984 → 984**. The crash log buffer had no entries during this probe window. DC07 Pro remained registered in Android audio policy.
- Zero rate writes, alternate-setting writes, driver-detach calls and audio payload bytes. The probe source contains no implementation for those actions.
- `isoStreamingVerified=false`, `bitPerfectVerified=false`.
- Registration is not physical-route proof. No playback, listening or DAC-display test was performed, so this run does not assert a new playback regression pass.
- Main `app/` source still has no differences from the preserved `main` baseline. No player, library, System EQ, DSP or preferred-mixer path changed.

## Decision and next experiment proposal

**Phase 7A produced a plausible stereo PCM16 candidate, with the clock/ownership and valid-transfer gates unresolved.** It neither proves nor disproves rootless direct playback on this firmware.

The next reviewed experiment should first be **ownership/readback/release only, with no audio**: pause normal playback; record audio-process and driver baseline; take only the descriptor-derived AudioControl/AudioStreaming interfaces; query source 5's range/current/validity; release and restore the original bindings. Do not touch HID or reset the device. Given the earlier MediaTek HAL cleanup crash, abort on an audio-process restart or failed restoration. If restoration cannot be completed, require physical unplug/replug rather than reset loops.

Only if that stage succeeds and confirms a usable 44.1 kHz clock should a separately approved short FLAC 44.1 kHz / 16-bit experiment use configuration 1, interface 1, alternate 1, endpoint 0x01 and feedback 0x81. It must use kyEQ-owned integer PCM, a pinned/licensed decoder, descriptor-derived timing, bounded transfer/completion/error accounting, and explicit cancel/drain/zero-bandwidth/release/rebind cleanup. No DSP, gain scaling or resampling. A DAC display of 44.1 kHz would verify rate only, not bit-perfect delivery.

No ownership/streaming implementation was added in this run. The [upstream/license/Media3 audit and full rollback plan](PHASE7A_DIRECT_USB_FEASIBILITY.md) remain applicable. Normal AndroidOutputEngine stays the default. **Stop after Phase 7A; do not start streaming without review.**

Follow-up: the [Phase 7B review](PHASE7B_USB_COEXISTENCE_SAFETY.md) adds iBasso UAC coexistence as a requirement and examines interface 0/1 ownership, Android release/reconnect semantics and a mandatory no-PCM recovery gate. It does not change this capture or establish a physical takeover result.
