/*
 * Copyright (C) 2008 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.providers.downloads;

import android.app.DownloadManager;
import android.app.job.JobParameters;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager.NameNotFoundException;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.http.X509TrustManagerExtensions;
import android.os.Bundle;
import android.security.net.config.ApplicationConfig;

import com.android.org.conscrypt.ConscryptNetworkSecurityPolicy;

import libcore.net.NetworkSecurityPolicy;

import java.security.GeneralSecurityException;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

class RealSystemFacade implements SystemFacade {
    private Context mContext;

    public RealSystemFacade(Context context) {
        mContext = context;
    }

    @Override
    public long currentTimeMillis() {
        return System.currentTimeMillis();
    }

    @Override
    public Network getNetwork(JobParameters params) {
        return params.getNetwork();
    }

    @Override
    public NetworkCapabilities getNetworkCapabilities(Network network) {
        return mContext.getSystemService(ConnectivityManager.class)
                .getNetworkCapabilities(network);
    }

    @Override
    public long getMaxBytesOverMobile() {
        final Long value = DownloadManager.getMaxBytesOverMobile(mContext);
        return (value == null) ? Long.MAX_VALUE : value;
    }

    @Override
    public long getRecommendedMaxBytesOverMobile() {
        final Long value = DownloadManager.getRecommendedMaxBytesOverMobile(mContext);
        return (value == null) ? Long.MAX_VALUE : value;
    }

    @Override
    public void sendBroadcast(Intent intent) {
        mContext.sendBroadcast(intent);
    }

    @Override
    public void sendBroadcast(Intent intent, String receiverPermission, Bundle options) {
        mContext.sendBroadcast(intent, receiverPermission, options);
    }

    @Override
    public boolean userOwnsPackage(int uid, String packageName) throws NameNotFoundException {
        return mContext.getPackageManager().getApplicationInfo(packageName, 0).uid == uid;
    }

    @Override
    public SSLContext getSSLContextForPackage(Context context, String packageName)
            throws GeneralSecurityException {
        ApplicationConfig appConfig;
        try {
            appConfig = ApplicationConfig.createInstanceForPackage(context, packageName);
        } catch (NameNotFoundException e) {
            // Unknown package -- fallback to the default SSLContext
            return SSLContext.getDefault();
        }

        X509TrustManager trustManager = appConfig.getTrustManager();
        if (android.security.Flags.dynamicNetworkSecurityPolicy()) {
            new X509TrustManagerExtensions(trustManager)
                    .setNetworkSecurityPolicy(
                            new ConscryptNetworkSecurityPolicy(
                                    appConfig.createNetworkSecurityPolicy()));
        } else if (com.android.org.conscrypt.net.flags.Flags
                .certificateTransparencyDefaultEnabled()) {
            NetworkSecurityPolicy.setInstance(appConfig.createNetworkSecurityPolicy());
        }

        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{trustManager}, null);
        return ctx;
    }

    /**
     * Returns whether cleartext network traffic (HTTP) is permitted for the provided package to
     * {@code host}.
     */
    public boolean isCleartextTrafficPermitted(String packageName, String host) {
        ApplicationConfig appConfig;
        try {
            appConfig = ApplicationConfig.createInstanceForPackage(mContext, packageName);
        } catch (NameNotFoundException e) {
            // Unknown package -- fail for safety
            return false;
        }
        return appConfig.isCleartextTrafficPermitted(host);
    }

    /**
     * Returns whether the provided package has per-domain configuration through its
     * network_security_config.xml. If the package is not found then true is returned
     * by default.
     * {@code packageName}.
     */
    @Override
    public boolean hasPerDomainConfig(String packageName) {
        try {
            return ApplicationConfig.createInstanceForPackage(mContext, packageName)
                    .hasPerDomainConfigs();
        } catch (NameNotFoundException e) {
            // Unknown package -- fail for safety
            return true;
        }
    }
}
