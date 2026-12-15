package dev.kyeq.usbprobe

/** No third-party DSP/decoder/driver embedded. Permission-authorized fd only. */
object NativeUsb {
    init { System.loadLibrary("kyeq_usb_probe") }
    external fun inspect(fd: Int, interfaces: IntArray): String
    external fun controlIn(fd: Int, request: Int, value: Int, index: Int, length: Int): IntArray?
    /** Read-only snapshot; unlike inspect(), does not submit even an invalid URB. */
    external fun ownershipSnapshot(fd: Int): String
    /** 1=conditional snd-usb-audio claim, 2=release this fd's claim, 3=reprobe AC0.
     * Only audio interfaces 0/1 are allowed; reprobe is restricted to interface 0. */
    external fun ownershipAction(fd: Int, action: Int, audioInterface: Int): IntArray
    /** Standard GET_INTERFACE for owned AudioStreaming interface 1. No SET_INTERFACE. */
    external fun streamingAlternate(fd: Int): IntArray
    /** Phase 7E only: fixed AC0/clock5 frequency control, 44100 target or 48000 restore.
     * No arbitrary request/interface/selector or payload is accepted. No streaming. */
    external fun clock5SetRate(fd: Int, rateHz: Int): IntArray
}
