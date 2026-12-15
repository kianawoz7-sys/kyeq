// Original capability-only probe. Uses the NDK's Linux UAPI declarations.
// Borrowed fd: never closed here. Phase 7A methods do not claim/detach.
// Phase 7C's separate allowlisted ownership actions are explicitly host gated.
#include <jni.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <cerrno>
#include <cstdint>
#include <sstream>
#include <string>
#include <cstring>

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

static jintArray result_pair(JNIEnv* env, int result, int error) {
    jint values[] = {result, error};
    auto array = env->NewIntArray(2);
    if (array) env->SetIntArrayRegion(array, 0, 2, values);
    return array;
}

// Phase 7C: a snapshot never claims an interface or submits an URB.
extern "C" JNIEXPORT jstring JNICALL
Java_dev_kyeq_usbprobe_NativeUsb_ownershipSnapshot(JNIEnv* env, jobject, jint fd) {
    std::ostringstream out;
    out << "{\"uid\":" << getuid() << ",\"pid\":" << getpid() << ",\"drivers\":[";
    for (unsigned int id = 0; id <= 2; ++id) {
        usbdevfs_getdriver driver{};
        driver.interface = id;
        const int result = ioctl(fd, USBDEVFS_GETDRIVER, &driver);
        const int error = result < 0 ? errno : 0;
        driver.driver[sizeof(driver.driver)-1] = '\0';
        if (id) out << ',';
        out << "{\"interface\":" << id << ",\"result\":" << result
            << ",\"errno\":" << error << ",\"name\":\"" << escape(driver.driver) << "\"}";
    }
    out << "]}";
    return env->NewStringUTF(out.str().c_str());
}

extern "C" JNIEXPORT jintArray JNICALL
Java_dev_kyeq_usbprobe_NativeUsb_ownershipAction(JNIEnv* env, jobject, jint fd,
    jint action, jint audioInterface) {
    // Reject HID, arbitrary ioctl numbers and other reconnect targets before any syscall.
    if ((audioInterface != 0 && audioInterface != 1) || action < 1 || action > 3 ||
        (action == 3 && audioInterface != 0)) return result_pair(env, -1, EINVAL);
    int result;
    if (action == 1) {
        usbdevfs_disconnect_claim claim{};
        claim.interface = static_cast<unsigned int>(audioInterface);
        claim.flags = USBDEVFS_DISCONNECT_CLAIM_IF_DRIVER;
        std::strcpy(claim.driver, "snd-usb-audio");
        // A changed/usbfs owner causes EBUSY. No unconditional detach fallback.
        result = ioctl(fd, USBDEVFS_DISCONNECT_CLAIM, &claim);
    } else if (action == 2) {
        auto id = static_cast<unsigned int>(audioInterface);
        // Raw release only; Android's Java helper would also reconnect immediately.
        result = ioctl(fd, USBDEVFS_RELEASEINTERFACE, &id);
    } else {
        usbdevfs_ioctl reconnect{};
        reconnect.ifno = 0;
        reconnect.ioctl_code = USBDEVFS_CONNECT;
        result = ioctl(fd, USBDEVFS_IOCTL, &reconnect);
    }
    return result_pair(env, result, result < 0 ? errno : 0);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_dev_kyeq_usbprobe_NativeUsb_streamingAlternate(JNIEnv* env, jobject, jint fd) {
    uint8_t alternate = 0;
    usbdevfs_ctrltransfer read{};
    read.bRequestType = 0x81; // IN | STANDARD | INTERFACE
    read.bRequest = 10; // GET_INTERFACE
    read.wIndex = 1;
    read.wLength = 1;
    read.timeout = 400;
    read.data = &alternate;
    const int result = ioctl(fd, USBDEVFS_CONTROL, &read);
    jint values[] = {result, result < 0 ? errno : 0, result == 1 ? alternate : -1};
    auto array = env->NewIntArray(3);
    if (array) env->SetIntArrayRegion(array, 0, 3, values);
    return array;
}

// Phase 7E clock-only experiment. Called only by the explicitly armed test APK.
// This narrow entry point cannot address HID2, vendor controls, other clocks or rates.
extern "C" JNIEXPORT jintArray JNICALL
Java_dev_kyeq_usbprobe_NativeUsb_clock5SetRate(JNIEnv* env, jobject, jint fd, jint rateHz) {
    if (rateHz != 44100 && rateHz != 48000) return result_pair(env, -1, EINVAL);
    uint8_t bytes[4];
    for (int i = 0; i < 4; ++i) bytes[i] = (static_cast<uint32_t>(rateHz) >> (8 * i)) & 0xff;
    usbdevfs_ctrltransfer write{};
    write.bRequestType = 0x21; // OUT | CLASS | INTERFACE
    write.bRequest = 1;       // UAC2 CUR (direction distinguishes SET from GET)
    write.wValue = 0x0100;    // CS_SAM_FREQ_CONTROL, master channel
    write.wIndex = 0x0500;    // clock entity 5, AudioControl interface 0
    write.wLength = sizeof(bytes);
    write.timeout = 400;
    write.data = bytes;
    const int result = ioctl(fd, USBDEVFS_CONTROL, &write);
    return result_pair(env, result, result < 0 ? errno : 0);
}
