package com.magiii.televipnext.features.ui.declutter;

import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.reflect.Method;

/**
 * Blocks Cherrygram's built-in AdsGram third-party ad network while honoring live runtime
 * toggles of {@link HideSponsoredAds}.
 */
public final class CherrygramAdBlocker {

    static final String CLS_ADS_GRAM_API = "uz.unnarsx.cherrygram.donates.adsgram.AdsGramApi";
    static final String CLS_NEWS_ADS_GRAM = "uz.unnarsx.cherrygram.donates.adsgram.NewsAdsGram";
    static final String CLS_ADS_GRAM_CELL = "uz.unnarsx.cherrygram.donates.adsgram.AdsGramCell";

    private static volatile boolean initialized = false;

    private CherrygramAdBlocker() {}

    static boolean shouldBlockMethod(String simpleClassName, String methodName) {
        if (simpleClassName == null || methodName == null) return false;
        switch (simpleClassName) {
            case "AdsGramApi":
                return "fetchRealIp".equals(methodName) || "loadAd".equals(methodName);
            case "NewsAdsGram":
                return "isEnabled".equals(methodName)
                        || "load".equals(methodName)
                        || "request".equals(methodName)
                        || "toSponsoredMessage".equals(methodName);
            case "AdsGramCell":
                return "setAd".equals(methodName) || "openTracking".equals(methodName);
            default:
                return false;
        }
    }

    public static synchronized void init() {
        if (initialized) return;
        Class<?> apiCls = ClassLoad.getClass(CLS_ADS_GRAM_API, Utils.classLoader, false);
        Class<?> newsCls = ClassLoad.getClass(CLS_NEWS_ADS_GRAM, Utils.classLoader, false);
        Class<?> cellCls = ClassLoad.getClass(CLS_ADS_GRAM_CELL, Utils.classLoader, false);
        initialized = true;
        if (apiCls == null && newsCls == null && cellCls == null) {
            return;
        }

        if (apiCls != null) {
            hookByPolicy(apiCls, "AdsGramApi");
        }
        if (newsCls != null) {
            hookByPolicy(newsCls, "NewsAdsGram");
        }
        if (cellCls != null) {
            hookByPolicy(cellCls, "AdsGramCell");
        }
    }

    private static void hookByPolicy(Class<?> cls, String simpleName) {
        try {
            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                if (!shouldBlockMethod(simpleName, name)) continue;
                m.setAccessible(true);
                if ("NewsAdsGram".equals(simpleName) && "isEnabled".equals(name)) {
                    if (m.getParameterCount() == 0 && m.getReturnType() == boolean.class) {
                        HMethod.hookMethod(m, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (HideSponsoredAds.isEnabled()) {
                                    param.setResult(Boolean.FALSE);
                                }
                            }
                        });
                    }
                } else if ("AdsGramCell".equals(simpleName) && "setAd".equals(name)) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (HideSponsoredAds.isEnabled()) {
                                if (param.thisObject instanceof View) {
                                    ((View) param.thisObject).setVisibility(View.GONE);
                                }
                                param.setResult(null);
                            }
                        }
                    });
                } else {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (HideSponsoredAds.isEnabled()) {
                                param.setResult(null);
                            }
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
