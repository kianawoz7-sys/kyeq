package dev.kyeq.usbprobe

/** No third-party DSP/decoder/driver embedded. Permission-authorized fd only. */
object NativeUsb {
    init { System.loadLibrary("kyeq_usb_probe") }
    external fun inspect(fd: Int, interfaces: IntArray): String
    external fun controlIn(fd: Int, request: Int, value: Int, index: Int, length: Int): IntArray?
}
