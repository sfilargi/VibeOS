// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.callvoice.core;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Exact 45-package Voice Isolation v2 whitelist from stock OnePlus 15R (macan)
 * {@code my_product/etc/vocalprominence-whitelist.xml}.
 *
 * Loaded by stock {@code AudioServiceExtImpl.initVocalProminenceList()} to gate
 * Voice Isolation v2 activation in {@code MODE_IN_COMMUNICATION} (VoIP).
 */
public final class VoiceIsolationWhitelist {

    public static final String TELECOM_PACKAGE = "com.android.server.telecom";

    private static final Set<String> PACKAGES;

    static {
        Set<String> s = new HashSet<>(64);
        s.add(TELECOM_PACKAGE);
        s.add("com.tencent.mm");
        s.add("com.tencent.wework");
        s.add("com.tencent.mobileqq");
        s.add("com.alibaba.android.rimet");
        s.add("com.ss.android.lark");
        s.add("com.whatsapp");
        s.add("com.instagram.android");
        s.add("us.zoom.videomeetings");
        s.add("com.imo.android.imoim");
        s.add("com.facebook.orca");
        s.add("jp.naver.line.android");
        s.add("com.zing.zalo");
        s.add("com.microsoft.teams");
        s.add("com.google.android.apps.tachyon");
        s.add("com.whatsapp.w4b");
        s.add("com.tencent.wemeet.app");
        s.add("com.gnet.onemeeting");
        s.add("com.tencent.tmgp.sgame");
        s.add("com.tencent.tmgp.pubgmhd");
        s.add("com.tencent.qidian");
        s.add("com.teamtalk.im");
        s.add("com.netease.yunxin.meeting");
        s.add("cn.sh.ideal.unifiedmeeting");
        s.add("com.tencent.lolm");
        s.add("com.tencent.ig");
        s.add("com.pubg.imobile");
        s.add("com.mobile.legends");
        s.add("com.dts.freefireth");
        s.add("com.dts.freefiremax");
        s.add("com.tencent.tmgp.dfm");
        s.add("com.tencent.tmgp.codev");
        s.add("com.tencent.mf.uam");
        s.add("com.tencent.tmgp.cf");
        s.add("com.tencent.tmgp.cod");
        s.add("com.netease.hyxd.nearme.gamecenter");
        s.add("com.netease.yhtj.nearme.gamecenter");
        s.add("com.tencent.tmgp.gnyx");
        s.add("com.garena.game.codm");
        s.add("com.axlebolt.standoff2");
        s.add("com.garena.game.df");
        s.add("com.proxima.dfm");
        s.add("com.netease.newspike");
        s.add("com.ubisoft.rainbowsixmobile.r6.fps.pvp.shooter");
        s.add("com.epicgames.fortnite");
        PACKAGES = Collections.unmodifiableSet(s);
    }

    private VoiceIsolationWhitelist() {}

    public static boolean contains(String packageName) {
        return packageName != null && !packageName.isEmpty() && PACKAGES.contains(packageName);
    }

    public static Set<String> packages() {
        return PACKAGES;
    }
}
