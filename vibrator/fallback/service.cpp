/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

// Same as vendor/qcom/opensource/vibrator/aidl/service.cpp

#define LOG_TAG "vibrator-qti-fallback"

#include <android-base/logging.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

#include <Vibrator.h>

using aidl::android::hardware::vibrator::Vibrator;

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(0);
    ABinderProcess_startThreadPool();

    std::shared_ptr<Vibrator> vib = ndk::SharedRefBase::make<Vibrator>();
    const std::string instance = std::string() + Vibrator::descriptor + "/default";
    CHECK_EQ(AServiceManager_addService(vib->asBinder().get(), instance.c_str()), STATUS_OK);

    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;  // should not be reached
}
