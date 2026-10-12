// Original capability-only probe. Uses the NDK's Linux UAPI declarations.
// Borrowed UsbDeviceConnection fd: never closed, claimed, reset or detached here.
#include <jni.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <cerrno>
#include <cstdint>
#include <sstream>
#include <string>

static std::string escape(const char* str) {
    std::string result;
    for (const unsigned char* p = reinterpret_cast<const unsigned char*>(str); *p; ++p) {
        if (*p == '"' || *p == '\\') result += '\\';
        if (*p >= 32) result += static_cast<char>(*p);
    }
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_dev_kyeq_usbprobe_NativeUsb_inspect(JNIEnv* env, jobject, jint fd, jintArray interfaces) {
    uint32_t caps = 0;
    const int capResult = ioctl(fd, USBDEVFS_GET_CAPABILITIES, &caps);
    const int capError = capResult < 0 ? errno : 0;
    const int speed = ioctl(fd, USBDEVFS_GET_SPEED, 0);
    const int speedError = speed < 0 ? errno : 0;

    // Deliberately invalid ISO request. The unsupported flag is rejected before
    // interface lookup/claim or HCD submission. Zero packets, no buffer/payload.
    // EINVAL proves ioctl validation was reached, NOT that valid ISO streaming works.
    usbdevfs_urb invalid{};
    invalid.type = USBDEVFS_URB_TYPE_ISO;
    invalid.flags = 0x80000000u;
    const int submit = ioctl(fd, USBDEVFS_SUBMITURB, &invalid);
    const int submitError = submit < 0 ? errno : 0;
    if (submit == 0) { // Defensive cleanup on a nonconforming kernel; still no payload.
        ioctl(fd, USBDEVFS_DISCARDURB, &invalid);
        void* completed = nullptr;
        ioctl(fd, USBDEVFS_REAPURBNDELAY, &completed);
    }
    std::ostringstream out;
    out << "{\"uid\":" << getuid() << ",\"pid\":" << getpid()
        << ",\"capsResult\":" << capResult << ",\"capsErrno\":" << capError
        << ",\"capsMask\":" << caps << ",\"speed\":" << speed
        << ",\"speedErrno\":" << speedError << ",\"invalidIsoResult\":" << submit
        << ",\"invalidIsoErrno\":" << submitError
        << ",\"isoStreamingVerified\":false,\"payloadBytes\":0,\"drivers\":[";
    const auto count = env->GetArrayLength(interfaces);
    auto ids = env->GetIntArrayElements(interfaces, nullptr);
    if (!ids) return nullptr;
    for (jsize i = 0; i < count; ++i) {
        usbdevfs_getdriver driver{};
        driver.interface = ids[i];
        const int result = ioctl(fd, USBDEVFS_GETDRIVER, &driver);
        const int error = result < 0 ? errno : 0;
        driver.driver[sizeof(driver.driver)-1] = '\0';
        if (i) out << ',';
        out << "{\"interface\":" << ids[i] << ",\"result\":" << result
            << ",\"errno\":" << error << ",\"name\":\"" << escape(driver.driver) << "\"}";
    }
    env->ReleaseIntArrayElements(interfaces, ids, JNI_ABORT);
    out << "]}";
    return env->NewStringUTF(out.str().c_str());
}

extern "C" JNIEXPORT jintArray JNICALL
Java_dev_kyeq_usbprobe_NativeUsb_controlIn(JNIEnv* env, jobject, jint fd,
    jint request, jint value, jint index, jint length) {
    if (length < 1 || length > 1538) return nullptr;
    uint8_t bytes[1538]{};
    usbdevfs_ctrltransfer read{};
    read.bRequestType = 0xa1; // IN | CLASS | INTERFACE. Only UAC2 GET_CUR / GET_RANGE.
    if (request != 1 && request != 2) return nullptr;
    read.bRequest = request;
    read.wValue = value;
    read.wIndex = index;
    read.wLength = length;
    read.timeout = 400;
    read.data = bytes;
    const int result = ioctl(fd, USBDEVFS_CONTROL, &read);
    const int error = result < 0 ? errno : 0;
    const int size = result > 0 && result <= length ? result : 0;
    jint values[1540]{};
    values[0] = result; values[1] = error;
    for (int i = 0; i < size; ++i) values[i + 2] = bytes[i];
    auto array = env->NewIntArray(size + 2);
    if (array) env->SetIntArrayRegion(array, 0, size + 2, values);
    return array;
}
