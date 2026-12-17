/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "vibratorfeature-wrapper"

#include <android-base/logging.h>
#include <android-base/properties.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

#include <chrono>
#include <thread>

#include <unistd.h>

#include "Vibrator.h"

using aidl::android::hardware::vibrator::IVibrator;
using aidl::android::hardware::vibrator::Vibrator;
using aidl::android::hardware::vibrator::VibratorTuner;

namespace {

// The stock HAL is restarted by init; restart with it to hold a binder to the new instance
void onHalDied(void*) {
    LOG(ERROR) << "Stock vibrator HAL died, restarting";
    _exit(EXIT_FAILURE);
}

// If the stock HAL never shows up, the framework would wait for IVibrator/default forever and
// the boot would hang. Fall back to the QTI HAL instead.
constexpr auto kHalTimeout = std::chrono::seconds(15);
constexpr auto kHalPollInterval = std::chrono::milliseconds(250);
// init starts vendor.vibrator-qti-fallback when this property is set
constexpr char kFallbackProp[] = "vendor.vibrator.qti_fallback";

ndk::SpAIBinder waitForHal(const std::string& instance) {
    const auto deadline = std::chrono::steady_clock::now() + kHalTimeout;
    do {
        ndk::SpAIBinder binder(AServiceManager_checkService(instance.c_str()));
        if (binder.get() != nullptr) return binder;
        std::this_thread::sleep_for(kHalPollInterval);
    } while (std::chrono::steady_clock::now() < deadline);
    return ndk::SpAIBinder();
}

[[noreturn]] void startFallback(const std::string& reason) {
    LOG(ERROR) << reason << ", falling back to the QTI vibrator HAL";
    if (!android::base::SetProperty(kFallbackProp, "1")) {
        LOG(ERROR) << "Failed to set " << kFallbackProp;
    }
    // Stay alive without serving anything: exiting would make init restart the wrapper
    for (;;) pause();
}

}  // namespace

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(2);

    const std::string halInstance = std::string(IVibrator::descriptor) + "/xiaomi";
    ndk::SpAIBinder halBinder = waitForHal(halInstance);
    if (halBinder.get() == nullptr) startFallback("No " + halInstance + " after 15 s");
    std::shared_ptr<IVibrator> hal = IVibrator::fromBinder(halBinder);
    if (hal == nullptr) startFallback("Bad binder for " + halInstance);

    static ndk::ScopedAIBinder_DeathRecipient deathRecipient(
            AIBinder_DeathRecipient_new(onHalDied));
    if (AIBinder_linkToDeath(halBinder.get(), deathRecipient.get(), nullptr) != STATUS_OK) {
        LOG(WARNING) << "Failed to link to the death of " << halInstance;
    }

    auto vibrator = ndk::SharedRefBase::make<Vibrator>(hal);
    const std::string instance = std::string(IVibrator::descriptor) + "/default";
    CHECK_EQ(AServiceManager_addService(vibrator->asBinder().get(), instance.c_str()), STATUS_OK);

    auto tuner = ndk::SharedRefBase::make<VibratorTuner>(vibrator);
    const std::string tunerInstance = std::string(VibratorTuner::descriptor) + "/default";
    if (AServiceManager_addService(tuner->asBinder().get(), tunerInstance.c_str()) != STATUS_OK) {
        LOG(WARNING) << "Failed to register " << tunerInstance;
    }

    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;  // should not be reached
}
