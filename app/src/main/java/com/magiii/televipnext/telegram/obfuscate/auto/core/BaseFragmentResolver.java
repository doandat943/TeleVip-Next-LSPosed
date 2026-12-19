package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;

/**
 * Resolves BaseController, ApplicationLoader, LaunchActivity, BaseFragment, and ActionBar mappings.
 */
public final class BaseFragmentResolver {

    private BaseFragmentResolver() {}

    public static final class BaseTargets {
        public final String baseControllerDesc;
        public final String applicationLoaderDesc;
        public final String launchActDesc;
        public final String baseFragmentDesc;
        public final String actionBarDesc;

        public BaseTargets(
                String baseControllerDesc,
                String applicationLoaderDesc,
                String launchActDesc,
                String baseFragmentDesc,
                String actionBarDesc) {
            this.baseControllerDesc = baseControllerDesc;
            this.applicationLoaderDesc = applicationLoaderDesc;
            this.launchActDesc = launchActDesc;
            this.baseFragmentDesc = baseFragmentDesc;
            this.actionBarDesc = actionBarDesc;
        }
    }

    public static BaseTargets resolveBaseAndFragment(MappingContext ctx, DexScanner scanner, ClassLoader classLoader) {
        String baseControllerDesc = MappingContext.getSuperDesc(classLoader, ClassNames.CONNECTIONS_MANAGER);
        if (baseControllerDesc == null) {
            baseControllerDesc = scanner.getSuperClass(DexScanner.javaToDesc(ClassNames.CONNECTIONS_MANAGER));
        }

        String applicationLoaderDesc = resolveApplicationLoader(ctx, scanner, classLoader);

        String baseFragmentDesc = MappingContext.getSuperDesc(classLoader, ClassNames.PROFILE_ACTIVITY);
        if (baseFragmentDesc == null) {
            baseFragmentDesc = scanner.getSuperClass(DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY));
        }
        if (baseFragmentDesc != null) {
            String cur = baseFragmentDesc;
            for (int hop = 0; hop < 6; hop++) {
                String sup = scanner.getSuperClass(cur);
                if (sup == null && classLoader != null) {
                    sup = MappingContext.getSuperDesc(classLoader, DexScanner.descToJava(cur));
                }
                if (sup == null || "Ljava/lang/Object;".equals(sup)) {
                    break;
                }
                cur = sup;
            }
            baseFragmentDesc = cur;
        }

        String launchActDesc = DexScanner.javaToDesc(ClassNames.LAUNCH_ACTIVITY);
        String actionBarDesc = null;

        if (baseFragmentDesc != null) {
            ctx.addClass(ClassNames.BASE_FRAGMENT, baseFragmentDesc);

            // LaunchActivity#presentFragment3: (BaseFragment, Z, Z) -> Z
            String presentFrag3 = scanner.findSingleMethod(launchActDesc, false, "Z", baseFragmentDesc, "Z", "Z");
            ctx.addMethod("LaunchActivity", "presentFragment3", presentFrag3);
            resolveLaunchLanguageAlertMethods(ctx, scanner, launchActDesc);

            resolveBaseFragmentMethods(ctx, scanner, baseFragmentDesc);
            actionBarDesc = resolveActionBar(ctx, scanner, baseFragmentDesc);
        }

        return new BaseTargets(baseControllerDesc, applicationLoaderDesc, launchActDesc, baseFragmentDesc, actionBarDesc);
    }

    private static String resolveApplicationLoader(MappingContext ctx, DexScanner scanner, ClassLoader classLoader) {
        String applicationLoaderDesc = null;
        if (MappingContext.hasClass(scanner, "Lorg/telegram/messenger/ApplicationLoader;")
                && MappingContext.hasStaticFieldOfType(scanner, "Lorg/telegram/messenger/ApplicationLoader;", "Landroid/content/Context;")) {
            applicationLoaderDesc = "Lorg/telegram/messenger/ApplicationLoader;";
        }
        if (applicationLoaderDesc == null) {
            String cur = scanner.getSuperClass("Lorg/telegram/messenger/ApplicationLoaderImpl;");
            if (cur == null) {
                cur = MappingContext.getSuperDesc(classLoader, "org.telegram.messenger.ApplicationLoaderImpl");
            }
            for (int hop = 0; hop < 4 && cur != null && !"Landroid/app/Application;".equals(cur); hop++) {
                if (MappingContext.hasStaticFieldOfType(scanner, cur, "Landroid/content/Context;")) {
                    applicationLoaderDesc = cur;
                    break;
                }
                cur = scanner.getSuperClass(cur);
            }
            if (applicationLoaderDesc == null) {
                applicationLoaderDesc = MappingContext.getSuperDesc(classLoader, "org.telegram.messenger.ApplicationLoaderImpl");
                if (applicationLoaderDesc == null) {
                    applicationLoaderDesc = scanner.getSuperClass("Lorg/telegram/messenger/ApplicationLoaderImpl;");
                }
                if (applicationLoaderDesc == null && MappingContext.hasClass(scanner, "Lorg/telegram/messenger/ApplicationLoader;")) {
                    applicationLoaderDesc = "Lorg/telegram/messenger/ApplicationLoader;";
                }
            }
        }
        if (applicationLoaderDesc != null) {
            ctx.addClass(ClassNames.APPLICATION_LOADER, applicationLoaderDesc);
            String appCtxField = MappingContext.hasFieldNamed(scanner, applicationLoaderDesc, "applicationContext")
                    ? "applicationContext"
                    : scanner.findSingleField(applicationLoaderDesc, true, "Landroid/content/Context;");
            if (appCtxField == null) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                        applicationLoaderDesc, "onCreate", new String[0], applicationLoaderDesc)) {
                    if ("Landroid/content/Context;".equals(wf.typeDesc)) {
                        appCtxField = wf.name;
                        break;
                    }
                }
            }
            if (appCtxField == null) {
                for (DexScanner.FieldInfo f : scanner.getFields(applicationLoaderDesc)) {
                    if (f.isStatic && "Landroid/content/Context;".equals(f.typeDesc)) {
                        appCtxField = f.name;
                        break;
                    }
                }
            }
            ctx.addField("ApplicationLoader", "applicationContext", appCtxField);
            resolveIsConnectionSlow(ctx, scanner, applicationLoaderDesc);
        }
        return applicationLoaderDesc;
    }

    private static void resolveIsConnectionSlow(
            MappingContext ctx, DexScanner scanner, String applicationLoaderDesc) {
        String resolved = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(applicationLoaderDesc)) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("isConnectionSlow".equals(m.name)) {
                resolved = m.name;
                break;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    applicationLoaderDesc, m.name, m.paramDescs, "Landroid/net/NetworkInfo;")) {
                if ("getSubtype".equals(ref.name) && "I".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    resolved = m.name;
                    break;
                }
            }
            if (resolved != null) break;
        }
        if (resolved != null) {
            ctx.addMethod("ApplicationLoader", "isConnectionSlow", resolved);
        }
    }

    private static void resolveBaseFragmentMethods(MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        // BaseFragment#getFragmentView: () -> View
        String getFragView = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
            if (!m.isStatic && "getFragmentView".equals(m.name)
                    && "Landroid/view/View;".equals(m.returnDesc) && m.paramDescs.length == 0) {
                getFragView = m.name;
                break;
            }
        }
        if (getFragView == null) {
            getFragView = scanner.findSingleMethod(baseFragmentDesc, false, "Landroid/view/View;");
        }
        ctx.addMethod("BaseFragment", "getFragmentView", getFragView);

        // BaseFragment#fragmentView: raw field or View field read by getFragmentView
        String fragViewField = MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "fragmentView")
                ? "fragmentView" : null;
        if (fragViewField == null && getFragView != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    baseFragmentDesc, getFragView, new String[0], baseFragmentDesc)) {
                if ("Landroid/view/View;".equals(rf.typeDesc)) {
                    fragViewField = rf.name;
                    break;
                }
            }
        }
        if (fragViewField != null) {
            ctx.addField("BaseFragment", "fragmentView", fragViewField);
        }

        String argsField = MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "arguments")
                ? "arguments"
                : scanner.findSingleField(baseFragmentDesc, false, "Landroid/os/Bundle;");
        if (argsField != null) {
            ctx.addField("BaseFragment", "arguments", argsField);
        }

        // BaseFragment#getParentActivity: () -> Activity
        String getParentAct = MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "getParentActivity")
                ? "getParentActivity"
                : scanner.findSingleMethod(baseFragmentDesc, false, "Landroid/app/Activity;");
        if (getParentAct != null) {
            ctx.addMethod("BaseFragment", "getParentActivity", getParentAct);
        }

        // BaseFragment#presentFragment: (BaseFragment) -> Z
        String bfPresentFrag = null;
        DexScanner.MethodInfo smallestBfPresent = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
            if (m.isStatic || m.name.startsWith("<") || m.name.startsWith("lambda$")) continue;
            if ("Z".equals(m.returnDesc) && m.paramDescs.length == 1
                    && baseFragmentDesc.equals(m.paramDescs[0])) {
                if ("presentFragment".equals(m.name)) {
                    bfPresentFrag = m.name;
                    break;
                }
                if (m.getInsnsSize() > 0 && (smallestBfPresent == null || m.getInsnsSize() < smallestBfPresent.getInsnsSize())) {
                    smallestBfPresent = m;
                }
            }
        }
        if (bfPresentFrag == null && smallestBfPresent != null) {
            bfPresentFrag = smallestBfPresent.name;
        }
        ctx.addMethod("BaseFragment", "presentFragment", bfPresentFrag);

        // BaseFragment#createView: (Context) -> android.view.View (smallest vs performCreateView)
        String bfCreateView = MappingContext.hasMethodNamed(scanner, baseFragmentDesc, "createView")
                ? "createView" : null;
        if (bfCreateView == null) {
            int minCreateInsns = Integer.MAX_VALUE;
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && m.paramDescs.length == 1
                        && "Landroid/content/Context;".equals(m.paramDescs[0])
                        && "Landroid/view/View;".equals(m.returnDesc)) {
                    int sz = m.getInsnsSize();
                    if (sz > 0 && sz < minCreateInsns) {
                        minCreateInsns = sz;
                        bfCreateView = m.name;
                    }
                }
            }
        }
        ctx.addMethod("BaseFragment", "createView", bfCreateView);

        // BaseFragment#finishFragment ()V and finishFragment(Z)Z
        String finish0 = MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "finishFragment")
                ? "finishFragment" : null;
        String finish1 = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
            if (!m.isStatic && "finishFragment".equals(m.name) && m.paramDescs.length == 1
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.returnDesc)) {
                finish1 = m.name;
                break;
            }
        }
        if (finish0 == null || finish1 == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.getInsnsSize() >= 10 && m.getInsnsSize() <= 40) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            baseFragmentDesc, m.name, new String[0], baseFragmentDesc)) {
                        if (ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0]) && "Z".equals(ref.returnDesc)) {
                            boolean writesBool = false;
                            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                    baseFragmentDesc, ref.name, ref.paramDescs, baseFragmentDesc)) {
                                if ("Z".equals(wf.typeDesc)) {
                                    writesBool = true;
                                    break;
                                }
                            }
                            if (writesBool) {
                                if (finish0 == null) finish0 = m.name;
                                if (finish1 == null) finish1 = ref.name;
                                break;
                            }
                        }
                    }
                    if (finish0 != null && finish1 != null) break;
                }
            }
        }
        if (finish0 != null) ctx.addMethod("BaseFragment", "finishFragment", finish0);
        if (finish1 != null) ctx.addMethod("BaseFragment", "finishFragmentBool", finish1);

        // BaseFragment#onBackPressed(Z)Z
        String bfOnBack = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
            if (!m.isStatic && "onBackPressed".equals(m.name) && m.paramDescs.length == 1
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.returnDesc)) {
                bfOnBack = m.name;
                break;
            }
        }
        if (bfOnBack == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])
                        && "Z".equals(m.returnDesc) && !m.name.equals(finish1)) {
                    boolean callsZeroZ = false;
                    boolean callsZeroV = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            baseFragmentDesc, m.name, m.paramDescs, baseFragmentDesc)) {
                        if (ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc)) callsZeroZ = true;
                        if (ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) callsZeroV = true;
                    }
                    if (callsZeroZ && callsZeroV) {
                        bfOnBack = m.name;
                        break;
                    }
                }
            }
        }
        if (bfOnBack != null) ctx.addMethod("BaseFragment", "onBackPressed", bfOnBack);

        // BaseFragment#onFragmentDestroy()V
        String bfDestroy = MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "onFragmentDestroy")
                ? "onFragmentDestroy" : null;
        if (bfDestroy == null) {
            int bestDestroyInsns = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0 && m.getInsnsSize() >= 90) {
                    boolean writesBool = false;
                    boolean writesDialog = false;
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            baseFragmentDesc, m.name, new String[0], baseFragmentDesc)) {
                        if ("Z".equals(wf.typeDesc)) writesBool = true;
                        if ("Landroid/app/Dialog;".equals(wf.typeDesc)) writesDialog = true;
                    }
                    if (writesBool && !writesDialog && m.getInsnsSize() > bestDestroyInsns) {
                        bestDestroyInsns = m.getInsnsSize();
                        bfDestroy = m.name;
                    }
                }
            }
        }
        if (bfDestroy != null) ctx.addMethod("BaseFragment", "onFragmentDestroy", bfDestroy);

        // BaseFragment#isSwipeBackEnabled: (MotionEvent) -> Z
        String bfSwipeBack = scanner.findSingleMethod(baseFragmentDesc, false, "Z", "Landroid/view/MotionEvent;");
        if (bfSwipeBack != null) {
            ctx.addMethod("BaseFragment", "isSwipeBackEnabled", bfSwipeBack);
        }

        // BaseFragment#isSupportEdgeToEdge()Z and drawEdgeNavigationBar()Z
        String bfSupportEdgeToEdge = MappingContext.hasZeroArgMethodNamed(
                scanner, baseFragmentDesc, "isSupportEdgeToEdge") ? "isSupportEdgeToEdge" : null;
        String bfDrawEdgeNavBar = MappingContext.hasZeroArgMethodNamed(
                scanner, baseFragmentDesc, "drawEdgeNavigationBar") ? "drawEdgeNavigationBar" : null;
        if (bfSupportEdgeToEdge == null || bfDrawEdgeNavBar == null) {
            Map<String, DexScanner.MethodInfo> zeroZMethods = new HashMap<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && "Z".equals(m.returnDesc)) {
                    zeroZMethods.put(m.name, m);
                }
            }
            for (DexScanner.MethodInfo m : zeroZMethods.values()) {
                if (m.getInsnsSize() >= 4 && m.getInsnsSize() <= 8) {
                    List<DexScanner.MethodRef> allCalls = scanner.getCalledMethodsInMethod(
                            baseFragmentDesc, m.name, m.paramDescs, null);
                    if (allCalls.size() == 1) {
                        DexScanner.MethodRef ref = allCalls.get(0);
                        DexScanner.MethodInfo target = zeroZMethods.get(ref.name);
                        if (target != null && ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc)
                                && !target.name.equals(m.name)
                                && target.getInsnsSize() >= 2 && target.getInsnsSize() <= 4) {
                            if (bfDrawEdgeNavBar == null) bfDrawEdgeNavBar = m.name;
                            if (bfSupportEdgeToEdge == null) bfSupportEdgeToEdge = target.name;
                            break;
                        }
                    }
                }
            }
        }
        if (bfSupportEdgeToEdge != null) {
            ctx.addMethod("BaseFragment", "isSupportEdgeToEdge", bfSupportEdgeToEdge);
        }
        if (bfDrawEdgeNavBar != null) {
            ctx.addMethod("BaseFragment", "drawEdgeNavigationBar", bfDrawEdgeNavBar);
        }

        // BaseFragment#onResume / DialogsActivity#onResume / MainTabsActivity#onResume
        if (MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "onResume")) {
            ctx.addMethod("BaseFragment", "onResume", "onResume");
            ctx.addMethod("DialogsActivity", "onResume", "onResume");
            ctx.addMethod("MainTabsActivity", "onResume", "onResume");
        } else {
            Set<String> dialogWrittenZ = new HashSet<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    boolean writesDlg = false;
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            baseFragmentDesc, m.name, new String[0], baseFragmentDesc)) {
                        if ("Landroid/app/Dialog;".equals(wf.typeDesc)) {
                            writesDlg = true;
                            break;
                        }
                    }
                    if (writesDlg) {
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                baseFragmentDesc, m.name, new String[0], baseFragmentDesc)) {
                            if ("Z".equals(wf.typeDesc)) dialogWrittenZ.add(wf.name);
                        }
                    }
                }
            }
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    boolean writesDlg = false;
                    boolean writesSameZ = false;
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            baseFragmentDesc, m.name, new String[0], baseFragmentDesc)) {
                        if ("Landroid/app/Dialog;".equals(wf.typeDesc)) writesDlg = true;
                        if ("Z".equals(wf.typeDesc) && dialogWrittenZ.contains(wf.name)) writesSameZ = true;
                    }
                    if (writesSameZ && !writesDlg) {
                        ctx.addMethod("BaseFragment", "onResume", m.name);
                        ctx.addMethod("DialogsActivity", "onResume", m.name);
                        ctx.addMethod("MainTabsActivity", "onResume", m.name);
                        break;
                    }
                }
            }
        }

        // BaseFragment#onPause()V
        if (MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "onPause")) {
            ctx.addMethod("BaseFragment", "onPause", "onPause");
        } else {
            String onResumeName = ctx.methodMap.get("BaseFragment#onResume");
            if (onResumeName != null) {
                Set<String> pausedZFields = new HashSet<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        baseFragmentDesc, onResumeName, new String[0], baseFragmentDesc)) {
                    if (!wf.isStatic && "Z".equals(wf.typeDesc)) {
                        pausedZFields.add(wf.name);
                    }
                }
                if (!pausedZFields.isEmpty()) {
                    String pauseMatch = null;
                    int pauseCount = 0;
                    for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                        if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0
                                || m.name.equals(onResumeName) || m.name.startsWith("<")) {
                            continue;
                        }
                        boolean writesSameZ = false;
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                baseFragmentDesc, m.name, new String[0], baseFragmentDesc)) {
                            if (!wf.isStatic && "Z".equals(wf.typeDesc) && pausedZFields.contains(wf.name)) {
                                writesSameZ = true;
                                break;
                            }
                        }
                        if (writesSameZ) {
                            pauseMatch = m.name;
                            pauseCount++;
                        }
                    }
                    if (pauseCount == 1 && pauseMatch != null) {
                        ctx.addMethod("BaseFragment", "onPause", pauseMatch);
                    }
                }
            }
        }
    }

    private static void resolveLaunchLanguageAlertMethods(
            MappingContext ctx, DexScanner scanner, String launchActDesc) {
        if (scanner == null || launchActDesc == null) return;
        String exactMain = null;
        String structuralMain = null;
        String exactInternal = null;
        String exactInternalLocaleInfo = null;
        String structuralInternal = null;
        String structuralInternalLocaleInfo = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.codeOff == 0) continue;
            boolean isInternalShape = (m.paramDescs.length == 3
                    || (m.paramDescs.length == 4 && "I".equals(m.paramDescs[3])))
                    && m.paramDescs[0].equals(m.paramDescs[1])
                    && m.paramDescs[0].startsWith("L")
                    && "Ljava/lang/String;".equals(m.paramDescs[2]);
            if (isInternalShape) {
                if ("showLanguageAlertInternal".equals(m.name)) {
                    exactInternal = m.name;
                    exactInternalLocaleInfo = m.paramDescs[0];
                } else if (structuralInternal == null
                        && (m.usesString("ChooseYourLanguage") || m.usesString("ChangeLanguageLater"))) {
                    structuralInternal = m.name;
                    structuralInternalLocaleInfo = m.paramDescs[0];
                }
            } else if (m.paramDescs.length == 0
                    || (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]))) {
                if ("showLanguageAlert".equals(m.name)) {
                    exactMain = m.name;
                } else if (structuralMain == null
                        && m.getInsnsSize() < 700
                        && m.usesString("ChooseYourLanguage")
                        && m.usesString("ChangeLanguageLater")) {
                    structuralMain = m.name;
                }
            }
        }
        String resolvedInternal = exactInternal != null ? exactInternal : structuralInternal;
        String resolvedLocaleInfo = exactInternal != null ? exactInternalLocaleInfo : structuralInternalLocaleInfo;
        if (resolvedInternal != null) {
            ctx.addMethod("LaunchActivity", "showLanguageAlertInternal", resolvedInternal);
        }
        if (resolvedLocaleInfo != null) {
            ctx.addClass(ClassNames.LOCALE_INFO, resolvedLocaleInfo);
        }
        String resolvedMain = exactMain != null ? exactMain : structuralMain;
        if (resolvedMain != null) {
            ctx.addMethod("LaunchActivity", "showLanguageAlert", resolvedMain);
        }
    }

    private static String resolveActionBar(MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String bestActionBar = null;
        String bestActionBarMeth = null;
        int bestAbMethods = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
            if (!m.isStatic && m.paramDescs.length == 1 && "Landroid/content/Context;".equals(m.paramDescs[0])
                    && m.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")) {
                int mCnt = scanner.getMethods(m.returnDesc).size();
                if (mCnt > bestAbMethods) {
                    bestAbMethods = mCnt;
                    bestActionBar = m.returnDesc;
                    bestActionBarMeth = m.name;
                }
            }
        }
        if (bestActionBar == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(baseFragmentDesc)) {
                if (!m.isStatic && m.paramDescs.length == 1 && "Landroid/content/Context;".equals(m.paramDescs[0])
                        && m.returnDesc.startsWith("L")
                        && !m.returnDesc.startsWith("Landroid/") && !m.returnDesc.startsWith("Ljava/")
                        && scanner.isSubclassOf(m.returnDesc, "Landroid/widget/FrameLayout;")) {
                    int mCnt = scanner.getMethods(m.returnDesc).size();
                    if (mCnt >= 30 && mCnt > bestAbMethods) {
                        bestAbMethods = mCnt;
                        bestActionBar = m.returnDesc;
                        bestActionBarMeth = m.name;
                    }
                }
            }
        }
        if (bestActionBar != null) {
            ctx.addClass("org.telegram.ui.ActionBar.ActionBar", bestActionBar);
            if (MappingContext.hasMethodNamed(scanner, baseFragmentDesc, "createActionBar")) {
                ctx.addMethod("BaseFragment", "createActionBar", "createActionBar");
            } else if (bestActionBarMeth != null) {
                ctx.addMethod("BaseFragment", "createActionBar", bestActionBarMeth);
            }
            String abField = MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "actionBar")
                    ? "actionBar"
                    : scanner.findSingleField(baseFragmentDesc, false, bestActionBar);
            if (abField != null) {
                ctx.addField("BaseFragment", "actionBar", abField);
            }
        }
        return bestActionBar;
    }

    public static void resolveActionBarMenuCallback(MappingContext ctx, DexScanner scanner, String actionBarDesc) {
        String abMenuClickDesc = UiCoreResolver.findActionBarMenuOnItemClick(scanner, actionBarDesc);
        String abMenuClickFieldHint = null;
        String abMenuClickMethodHint = null;
        if (abMenuClickDesc == null && actionBarDesc != null) {
            String[] traced = UiCoreResolver.findActionBarMenuOnItemClickViaMenu(scanner, actionBarDesc);
            if (traced != null) {
                abMenuClickDesc = traced[0];
                abMenuClickFieldHint = traced[1];
                abMenuClickMethodHint = traced[2];
            }
        }
        if (abMenuClickDesc != null) {
            ctx.addClass(ClassNames.ACTION_BAR_MENU_ON_ITEM_CLICK, abMenuClickDesc);
            String onItemClickName = abMenuClickMethodHint != null
                    ? abMenuClickMethodHint
                    : (MappingContext.hasMethodNamed(scanner, abMenuClickDesc, "onItemClick")
                            ? "onItemClick"
                            : scanner.findSingleMethod(abMenuClickDesc, false, "V", "I"));
            if (onItemClickName != null) {
                ctx.addMethod("ActionBar$ActionBarMenuOnItemClick", "onItemClick", onItemClickName);
            }
            if (actionBarDesc != null) {
                String cbField = abMenuClickFieldHint != null
                        ? abMenuClickFieldHint
                        : (MappingContext.hasFieldNamed(scanner, actionBarDesc, "actionBarMenuOnItemClick")
                                ? "actionBarMenuOnItemClick"
                                : scanner.findSingleField(actionBarDesc, false, abMenuClickDesc));
                if (cbField != null) {
                    ctx.addField("ActionBar", "actionBarMenuOnItemClick", cbField);
                }
            }
        }
    }
}
