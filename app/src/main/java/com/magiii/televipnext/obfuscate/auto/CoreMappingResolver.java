package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.clients.ClientManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Orchestrates core BaseController, Messenger, FileLoader, and SendMessagesHelper mappings and delegates domain resolution.
 */
final class CoreMappingResolver {

    private CoreMappingResolver() {}

    static void resolveAll(MappingContext ctx, DexScanner scanner, ClassLoader classLoader) {
        // 1. Reflection-based superclasses (immune to R8), with DEX fallback
        String baseControllerDesc = MappingContext.getSuperDesc(classLoader, ClassNames.CONNECTIONS_MANAGER);
        if (baseControllerDesc == null) {
            baseControllerDesc = scanner.getSuperClass(DexScanner.javaToDesc(ClassNames.CONNECTIONS_MANAGER));
        }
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
        }

        String launchActDesc = DexScanner.javaToDesc(ClassNames.LAUNCH_ACTIVITY);
        String launchFrameField = scanner.findSingleField(launchActDesc, false, "Landroid/widget/FrameLayout;");
        if (launchFrameField == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(launchActDesc)) {
                if (!f.isStatic && "frameLayout".equals(f.name) && "Landroid/widget/FrameLayout;".equals(f.typeDesc)) {
                    launchFrameField = f.name;
                    break;
                }
            }
        }
        ctx.addField("LaunchActivity", "frameLayout", launchFrameField);

        String actionBarDesc = null;
        if (baseFragmentDesc != null) {
            ctx.addClass("org.telegram.ui.ActionBar.BaseFragment", baseFragmentDesc);

            // LaunchActivity#presentFragment3: (BaseFragment, Z, Z) -> Z
            String presentFrag3 = scanner.findSingleMethod(launchActDesc, false, "Z", baseFragmentDesc, "Z", "Z");
            ctx.addMethod("LaunchActivity", "presentFragment3", presentFrag3);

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

            // BaseFragment#onResume / DialogsActivity#onResume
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

            // Resolve ActionBar via BaseFragment method (Context) -> ActionBar (largest ActionBar/ non-SimpleActionBar return type)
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
                actionBarDesc = bestActionBar;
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
        }

        // 2. PhotoViewer -> MessageObject, ChatActivity, PhotoViewerProvider
        String photoViewerDesc = DexScanner.javaToDesc(ClassNames.PHOTO_VIEWER);
        String msgObjDesc = null;
        String chatActDesc = null;
        String pvProviderDesc = null;

        String chatOpenPhoto = null;
        for (int pass = 0; pass < 2 && msgObjDesc == null; pass++) {
            for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 6
                        && "J".equals(m.paramDescs[2]) && "J".equals(m.paramDescs[3]) && "J".equals(m.paramDescs[4])
                        && (pass == 0
                                ? m.paramDescs[0].startsWith("Lorg/telegram/messenger/")
                                : (m.paramDescs[0].startsWith("L") && !m.paramDescs[0].startsWith("Ljava/") && !m.paramDescs[0].startsWith("Landroid/")))
                        && (pass == 0
                                ? m.paramDescs[1].startsWith("Lorg/telegram/ui/")
                                : (baseFragmentDesc != null
                                        ? scanner.isSubclassOf(m.paramDescs[1], baseFragmentDesc)
                                        : (m.paramDescs[1].startsWith("L") && !m.paramDescs[1].startsWith("Ljava/") && !m.paramDescs[1].startsWith("Landroid/"))))
                        && m.paramDescs[5].startsWith("L")
                        && !m.paramDescs[5].startsWith("Ljava/")
                        && !m.paramDescs[5].startsWith("Landroid/")) {
                    msgObjDesc = m.paramDescs[0];
                    chatActDesc = m.paramDescs[1];
                    pvProviderDesc = m.paramDescs[5];
                    chatOpenPhoto = m.name;
                    break;
                }
            }
        }
        // Prefer exact 6-arg overload used by virtuals/ui/PhotoViewer: (MessageObject, J, J, J, PhotoViewerProvider, Z)
        String callerOpenPhoto = null;
        if (msgObjDesc != null && pvProviderDesc != null) {
            callerOpenPhoto = scanner.findSingleMethod(photoViewerDesc, false, "Z",
                    msgObjDesc, "J", "J", "J", pvProviderDesc, "Z");
        }
        if (callerOpenPhoto != null) {
            ctx.addMethod("PhotoViewer", "openPhoto", callerOpenPhoto);
        } else if (chatOpenPhoto != null) {
            ctx.addMethod("PhotoViewer", "openPhoto", chatOpenPhoto);
        }
        // PhotoViewer#getInstance: largest static () -> PhotoViewer
        DexScanner.MethodInfo bestPvInst = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
            if (m.isStatic && photoViewerDesc.equals(m.returnDesc) && m.paramDescs.length == 0) {
                if (bestPvInst == null || m.getInsnsSize() > bestPvInst.getInsnsSize()) {
                    bestPvInst = m;
                }
            }
        }
        if (bestPvInst != null) {
            ctx.addMethod("PhotoViewer", "getInstance", bestPvInst.name);
        }

        // PhotoViewer#setParentActivity: prefer 1-arg (Activity) -> V, else largest (Activity, ...) -> V
        String setParentExact = scanner.findSingleMethod(photoViewerDesc, false, "V", "Landroid/app/Activity;");
        if (setParentExact != null) {
            ctx.addMethod("PhotoViewer", "setParentActivity", setParentExact);
        } else {
            DexScanner.MethodInfo bestSetParent = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 1 && m.paramDescs.length <= 3) {
                    boolean hasActivity = false;
                    for (String p : m.paramDescs) {
                        if ("Landroid/app/Activity;".equals(p)) {
                            hasActivity = true;
                            break;
                        }
                    }
                    if (hasActivity && (bestSetParent == null || m.getInsnsSize() > bestSetParent.getInsnsSize())) {
                        bestSetParent = m;
                    }
                }
            }
            if (bestSetParent != null) {
                ctx.addMethod("PhotoViewer", "setParentActivity", bestSetParent.name);
            }
        }

        // PhotoViewer#setIsAboutToSwitchToIndex: larger (I, Z, Z, Z) -> V or R8-reordered (Z, Z, Z, I) -> V
        DexScanner.MethodInfo bestSwitchIdx = null;
        DexScanner.MethodInfo smallSwitchIdx = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
            boolean matchesSig = !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                    && (("I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]))
                        || ("Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && "Z".equals(m.paramDescs[2]) && "I".equals(m.paramDescs[3])));
            if (matchesSig) {
                if (bestSwitchIdx == null || m.getInsnsSize() > bestSwitchIdx.getInsnsSize()) {
                    bestSwitchIdx = m;
                }
                if (smallSwitchIdx == null || m.getInsnsSize() < smallSwitchIdx.getInsnsSize()) {
                    smallSwitchIdx = m;
                }
            }
        }
        if (bestSwitchIdx != null) {
            ctx.addMethod("PhotoViewer", "setIsAboutToSwitchToIndex", bestSwitchIdx.name);
            if (smallSwitchIdx != null && !smallSwitchIdx.name.equals(bestSwitchIdx.name)) {
                Set<String> smallSubItems = new HashSet<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(photoViewerDesc, smallSwitchIdx.name, smallSwitchIdx.paramDescs, photoViewerDesc)) {
                    if (rf.typeDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                            || (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/")
                            && !rf.typeDesc.startsWith("Landroid/") && !rf.typeDesc.startsWith("["))) {
                        int mCnt = scanner.getMethods(rf.typeDesc).size();
                        if (mCnt >= 20 && mCnt <= 70) {
                            smallSubItems.add(rf.name);
                        }
                    }
                }
                String galleryField = null;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(photoViewerDesc, bestSwitchIdx.name, bestSwitchIdx.paramDescs, photoViewerDesc)) {
                    if (smallSubItems.contains(rf.name)) {
                        galleryField = rf.name;
                        break;
                    }
                }
                if (galleryField != null) {
                    ctx.addField("PhotoViewer", "galleryButton", galleryField);
                }
            }
        }

        // SecretMediaViewer#closePhoto & openMedia & onClose
        String secretViewerDesc = DexScanner.javaToDesc(ClassNames.SECRET_MEDIA_VIEWER);
        DexScanner.MethodInfo bestClosePhoto = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(secretViewerDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                if (bestClosePhoto == null || m.getInsnsSize() > bestClosePhoto.getInsnsSize()) {
                    bestClosePhoto = m;
                }
            }
        }
        if (bestClosePhoto != null) {
            ctx.addMethod("SecretMediaViewer", "closePhoto", bestClosePhoto.name);
        }

        if (msgObjDesc != null) {
            DexScanner.MethodInfo openMediaMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(secretViewerDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                        && msgObjDesc.equals(m.paramDescs[0])) {
                    if (openMediaMethod == null || m.getInsnsSize() > openMediaMethod.getInsnsSize()) {
                        openMediaMethod = m;
                    }
                }
            }
            String resolvedOnClose = null;
            if (openMediaMethod != null) {
                ctx.addMethod("SecretMediaViewer", "openMedia", openMediaMethod.name);
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(secretViewerDesc, openMediaMethod.name, openMediaMethod.paramDescs, secretViewerDesc)) {
                    if ("Ljava/lang/Runnable;".equals(wf.typeDesc)) {
                        resolvedOnClose = wf.name;
                        ctx.addField("SecretMediaViewer", "onClose", wf.name);
                        break;
                    }
                }
            }
            if (resolvedOnClose == null && bestClosePhoto != null) {
                // Fallback when openMedia was R8-inlined: closePhoto writes onOpenAnimation 3x & onClose once (and reads onClose >= 2x)
                Map<String, Integer> readCounts = new LinkedHashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        secretViewerDesc, bestClosePhoto.name, bestClosePhoto.paramDescs, secretViewerDesc)) {
                    if ("Ljava/lang/Runnable;".equals(rf.typeDesc)) {
                        readCounts.put(rf.name, readCounts.getOrDefault(rf.name, 0) + 1);
                    }
                }
                Map<String, Integer> writeCounts = new LinkedHashMap<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        secretViewerDesc, bestClosePhoto.name, bestClosePhoto.paramDescs, secretViewerDesc)) {
                    if ("Ljava/lang/Runnable;".equals(wf.typeDesc)) {
                        writeCounts.put(wf.name, writeCounts.getOrDefault(wf.name, 0) + 1);
                    }
                }
                for (Map.Entry<String, Integer> e : readCounts.entrySet()) {
                    if (e.getValue() >= 2 && Integer.valueOf(1).equals(writeCounts.get(e.getKey()))) {
                        resolvedOnClose = e.getKey();
                        break;
                    }
                }
                if (resolvedOnClose != null) {
                    ctx.addField("SecretMediaViewer", "onClose", resolvedOnClose);
                }
            }

            ctx.addClass(ClassNames.MESSAGE_OBJECT, msgObjDesc);
            ctx.addField("MessageObject", "messageOwner",
                    scanner.findSingleField(msgObjDesc, false, DexScanner.javaToDesc(ClassNames.MESSAGE)));
            String instDialogId = scanner.findSingleMethod(msgObjDesc, false, "J");
            if (instDialogId != null) {
                ctx.addMethod("MessageObject", "getDialogId", instDialogId);
            } else {
                String msgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
                String staticDialogId = scanner.findSingleMethod(msgObjDesc, true, "J", msgDesc);
                if (staticDialogId == null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                        if (m.isStatic && "J".equals(m.returnDesc) && m.paramDescs.length == 1
                                && msgDesc.equals(m.paramDescs[0]) && m.readsFieldNamed("dialog_id")) {
                            staticDialogId = m.name;
                            break;
                        }
                    }
                }
                if (staticDialogId != null) {
                    ctx.addMethod("MessageObject", "getDialogId", staticDialogId);
                }
            }
            DexScanner.MethodInfo isSecretMethod = null;
            DexScanner.MethodInfo bestCanForward = null;
            boolean exactCanForward = false;
            String secretMsgDesc = "Lorg/telegram/tgnet/TLRPC$TL_message_secret;";
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    if (m.readsFieldNamed("voice")) {
                        ctx.addMethod("MessageObject", "isVoice", m.name);
                    } else if ("canForwardMessage".equals(m.name)) {
                        bestCanForward = m;
                        exactCanForward = true;
                    } else if (!exactCanForward && m.readsFieldNamed("noforwards")) {
                        if (bestCanForward == null || m.getInsnsSize() < bestCanForward.getInsnsSize()) {
                            bestCanForward = m;
                        }
                    } else if (m.checksInstanceOf(secretMsgDesc)) {
                        if (isSecretMethod == null || m.getInsnsSize() < isSecretMethod.getInsnsSize()) {
                            isSecretMethod = m;
                        }
                    }
                }
            }
            if (bestCanForward != null) {
                ctx.addMethod("MessageObject", "canForwardMessage", bestCanForward.name);
            }
            if (isSecretMethod == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                            && (m.readsFieldNamed("destroyTime") || m.readsFieldNamed("destroyTimeMillis"))) {
                        isSecretMethod = m;
                        break;
                    }
                }
            }
            if (isSecretMethod != null) {
                ctx.addMethod("MessageObject", "isSecret", isSecretMethod.name);
            }

            // Resolve TLRPC$MessageMedia#ttl_seconds and MessageObject#isSecretMedia()
            String msgMediaDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$MessageMedia");
            String ttlSecField = null;
            if (msgMediaDesc != null && MappingContext.hasFieldNamed(scanner, msgMediaDesc, "ttl_seconds")) {
                ttlSecField = "ttl_seconds";
                ctx.addField("TLRPC$MessageMedia", "ttl_seconds", ttlSecField);
            }
            if (MappingContext.hasZeroArgMethodNamed(scanner, msgObjDesc, "isSecretMedia")) {
                ctx.addMethod("MessageObject", "isSecretMedia", "isSecretMedia");
            } else if (msgMediaDesc != null && ttlSecField != null) {
                DexScanner.MethodInfo bestIsSecretMedia = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                    if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                    boolean readsTtlSec = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgObjDesc, m.name, m.paramDescs, msgMediaDesc)) {
                        if (ttlSecField.equals(rf.name) && "I".equals(rf.typeDesc)) {
                            readsTtlSec = true;
                            break;
                        }
                    }
                    if (!readsTtlSec) continue;
                    // isSecretMedia() reads both TLRPC$Message.ttl and TLRPC$MessageMedia.ttl_seconds
                    // (usually ~70-130 insns, vs shorter ~25-insn isRoundVideo/etc. helpers)
                    if (m.readsFieldNamed("ttl") || m.checksInstanceOf(secretMsgDesc)) {
                        if (bestIsSecretMedia == null || m.getInsnsSize() < bestIsSecretMedia.getInsnsSize()) {
                            bestIsSecretMedia = m;
                        }
                    }
                }
                if (bestIsSecretMedia != null) {
                    ctx.addMethod("MessageObject", "isSecretMedia", bestIsSecretMedia.name);
                }
            }
            CoreMediaMappingResolver.resolveMessageObjectAudio(ctx, scanner, msgObjDesc);
        }

        if (chatActDesc != null) {
            ctx.addClass(ClassNames.CHAT_ACTIVITY, chatActDesc);
            String chatCreateView = MappingContext.hasMethodNamed(scanner, chatActDesc, "createView")
                    ? "createView"
                    : scanner.findSingleMethod(chatActDesc, false, "Landroid/view/View;", "Landroid/content/Context;");
            ctx.addMethod("ChatActivity", "createView", chatCreateView);

            String chatSwipeBack = scanner.findSingleMethod(chatActDesc, false, "Z", "Landroid/view/MotionEvent;");
            if (chatSwipeBack == null) chatSwipeBack = ctx.methodMap.get("BaseFragment#isSwipeBackEnabled");
            if (chatSwipeBack != null) ctx.addMethod("ChatActivity", "isSwipeBackEnabled", chatSwipeBack);

            String scrollToMsg = CorePrivacyAndStorageMappingResolver.resolveScrollToMessageIdMethod(scanner, chatActDesc);
            if (scrollToMsg != null) {
                ctx.addMethod("ChatActivity", "scrollToMessageId", scrollToMsg);
            }
            String fillMenuName = null;
            String[] fillMenuParams = null;
            if (msgObjDesc != null) {
                String[][] fillMenuVariants = new String[][]{
                        {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"},
                        {msgObjDesc, msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"},
                        {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/lang/CharSequence;"},
                        {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Landroid/view/View;"},
                        {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/HashMap;"},
                        {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"}
                };
                for (String[] variant : fillMenuVariants) {
                    fillMenuName = scanner.findSingleMethod(chatActDesc, false, "V", variant);
                    if (fillMenuName != null) {
                        fillMenuParams = variant;
                        break;
                    }
                }
                if (fillMenuName == null) {
                    DexScanner.MethodInfo bestFillMenu = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                        if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 4
                                || !msgObjDesc.equals(m.paramDescs[0]) || m.getInsnsSize() <= 1000) {
                            continue;
                        }
                        int alCount = 0;
                        for (String p : m.paramDescs) {
                            if ("Ljava/util/ArrayList;".equals(p)) alCount++;
                        }
                        if (alCount >= 3 && (bestFillMenu == null || m.getInsnsSize() > bestFillMenu.getInsnsSize())) {
                            bestFillMenu = m;
                        }
                    }
                    if (bestFillMenu != null) {
                        fillMenuName = bestFillMenu.name;
                        fillMenuParams = bestFillMenu.paramDescs;
                    }
                }
                ctx.addMethod("ChatActivity", "fillMessageMenu", fillMenuName);
                String getMsgTypeName = scanner.findMethodByString(chatActDesc, "attheme", false, "I", msgObjDesc);
                if (getMsgTypeName != null) {
                    ctx.addMethod("ChatActivity", "getMessageType", getMsgTypeName);
                }
                boolean ttlObf = !MappingContext.hasFieldNamed(scanner, DexScanner.javaToDesc(ClassNames.MESSAGE), "ttl");
                for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                    if (!m.isStatic && !"V".equals(m.returnDesc)) {
                        boolean nonStdRet = m.returnDesc.startsWith("L")
                                && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/");
                        if (m.paramDescs.length == 2 && msgObjDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                                && ((m.readsFieldNamed("ttl") && m.readsFieldNamed("destroyTime"))
                                    || (ttlObf && m.containsConstInt(0x7FFFFFFF) && nonStdRet))) {
                            ctx.addMethod("ChatActivity", "sendSecretMessageRead", m.name);
                        } else if (m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])
                                && m.containsConstInt(0x7FFFFFFF)
                                && (m.readsFieldNamed("ttl") || (ttlObf && nonStdRet))) {
                            ctx.addMethod("ChatActivity", "sendSecretMediaDelete", m.name);
                        }
                    }
                }
            }
            DexScanner.MethodInfo bestOpt = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                    if (bestOpt == null || m.getInsnsSize() > bestOpt.getInsnsSize()) {
                        bestOpt = m;
                    }
                } else if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0 && m.readsFieldNamed("noforwards")) {
                    ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", m.name);
                }
            }
            if (bestOpt != null && bestOpt.getInsnsSize() > 500) {
                ctx.addMethod("ChatActivity", "processSelectedOption", bestOpt.name);
            }
            if (msgObjDesc != null) {
                String probeMethod = fillMenuName != null ? fillMenuName : (bestOpt != null ? bestOpt.name : null);
                String[] probeParams = fillMenuName != null
                        ? fillMenuParams
                        : (bestOpt != null ? new String[]{"I"} : null);
                if (probeMethod != null && probeParams != null) {
                    Map<String, Integer> moReads = new HashMap<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(chatActDesc, probeMethod, probeParams, chatActDesc)) {
                        if (msgObjDesc.equals(rf.typeDesc)) {
                            Integer c = moReads.get(rf.name);
                            moReads.put(rf.name, c == null ? 1 : c + 1);
                        }
                    }
                    String bestSelectedObj = null;
                    int bestReads = 0;
                    for (Map.Entry<String, Integer> e : moReads.entrySet()) {
                        if (e.getValue() > bestReads) {
                            bestReads = e.getValue();
                            bestSelectedObj = e.getKey();
                        }
                    }
                    if (bestSelectedObj != null) {
                        ctx.addField("ChatActivity", "selectedObject", bestSelectedObj);
                    }
                }
            }

            UiMappingResolver.resolveChatPinnedMessageView(ctx, scanner, chatActDesc);
            UiMappingResolver.resolveChatForwardPanelTargets(ctx, scanner, chatActDesc);
            UiMappingResolver.resolveChatPullUpTargets(ctx, scanner, chatActDesc, baseFragmentDesc);
            CoreChatCellMappingResolver.resolveChatActivityFeedAdapter(ctx, scanner, chatActDesc);
        }

        if (pvProviderDesc != null) {
            ctx.addClass(ClassNames.PHOTO_VIEWER_PROVIDER, pvProviderDesc);
            if (msgObjDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(pvProviderDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 5 && msgObjDesc.equals(m.paramDescs[0])
                            && "I".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]) && "Z".equals(m.paramDescs[4])) {
                        ctx.addMethod("PhotoViewer$PhotoViewerProvider", "getPlaceForPhoto", m.name);
                        String placeDesc = m.returnDesc;
                        if (placeDesc != null && placeDesc.startsWith("L")) {
                            ctx.addClass("org.telegram.ui.PhotoViewer$PlaceProviderObject", placeDesc);
                            String imgRecvField = scanner.findSingleField(placeDesc, false, "Lorg/telegram/messenger/ImageReceiver;");
                            if (imgRecvField != null) {
                                ctx.addField("PhotoViewer$PlaceProviderObject", "imageReceiver", imgRecvField);
                            }
                        }
                        break;
                    }
                }
            }
        }

        // 3. BaseController subclasses
        String msgCtrlDesc = null;
        String userConfigDesc = null;
        boolean tgnetObfuscated = !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.MESSAGE))
                || !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_OBJECT))
                || !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_UPDATE_DELETE_MESSAGES));
        String tlObjectDescEarly = TgnetMappingResolver.extractConnectionsManagerTypes(ctx, scanner);
        if (tgnetObfuscated) {
            TgnetMappingResolver.resolveObfuscatedTgnetBase(ctx, scanner, msgObjDesc, chatActDesc);
            CorePrivacyAndStorageMappingResolver.resolveObfuscatedNoForwardsMethods(ctx, scanner, msgObjDesc, chatActDesc);
        }
        String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        if (tlObjectDescEarly != null && DexScanner.javaToDesc(ClassNames.TL_OBJECT).equals(tlObjectDesc)) {
            tlObjectDesc = tlObjectDescEarly;
        }
        String sponsoredReqDescHint = null;
        if (tgnetObfuscated) {
            sponsoredReqDescHint = TgnetMappingResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObjectDesc);
        }
        String tlEncChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_ENCRYPTED_CHAT);
        String tlMessageDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);

        if (baseControllerDesc != null) {
            userConfigDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "userconfing");
            if (userConfigDesc == null) {
                userConfigDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "userconfig");
            }
            if (userConfigDesc != null) {
                ctx.addClass(ClassNames.USER_CONFIG, userConfigDesc);
                if (baseFragmentDesc != null) {
                    String bfGetUc = scanner.findSingleMethod(baseFragmentDesc, false, userConfigDesc);
                    ctx.addMethod("BaseFragment", "getUserConfig", bfGetUc);
                    if (MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "currentAccount")) {
                        ctx.addField("BaseFragment", "currentAccount", "currentAccount");
                    } else if (bfGetUc != null) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                baseFragmentDesc, bfGetUc, new String[0], baseFragmentDesc)) {
                            if ("I".equals(rf.typeDesc)) {
                                ctx.addField("BaseFragment", "currentAccount", rf.name);
                                break;
                            }
                        }
                    }
                }
                String getInstName = scanner.findSingleMethod(userConfigDesc, true, userConfigDesc, "I");
                ctx.addMethod("UserConfig", "getInstance", getInstName);
                String selectedAccField = CorePrivacyAndStorageMappingResolver.resolveSelectedAccountField(scanner, userConfigDesc, getInstName);
                ctx.addField("UserConfig", "selectedAccount", selectedAccField);
                if (tgnetObfuscated && tlObjectDesc != null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                        if (!m.isStatic && m.paramDescs.length == 0
                                && scanner.isSubclassOf(m.returnDesc, tlObjectDesc)
                                && scanner.getFields(m.returnDesc).size() >= 40) {
                            ctx.addClass(ClassNames.TLRPC_USER, m.returnDesc);
                            ctx.addMethod("UserConfig", "getCurrentUser", m.name);
                            break;
                        }
                    }
                } else {
                    ctx.addMethod("UserConfig", "getCurrentUser",
                            scanner.findSingleMethod(userConfigDesc, false, DexScanner.javaToDesc(ClassNames.TLRPC_USER)));
                }
                if (tgnetObfuscated && ctx.classMap.containsKey(ClassNames.TLRPC_USER)
                        && ctx.classMap.containsKey(ClassNames.TLRPC_USER_STATUS)) {
                    String resolvedUserDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TLRPC_USER));
                    String resolvedStatusDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TLRPC_USER_STATUS));
                    if (!MappingContext.hasFieldNamed(scanner, resolvedUserDesc, "status")) {
                        String stFld = scanner.findSingleField(resolvedUserDesc, false, resolvedStatusDesc);
                        if (stFld != null) {
                            ctx.addField("TLRPC$User", "status", stFld);
                        }
                    }
                }
                ctx.addMethod("UserConfig", "getClientUserId",
                        scanner.findSingleMethod(userConfigDesc, false, "J"));
                for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0 && m.readsFieldNamed("premium")) {
                        ctx.addMethod("UserConfig", "isPremium", m.name);
                        break;
                    }
                }
                if (!ctx.methodMap.containsKey("UserConfig#isPremium")) {
                    String tlUserDescForPrem = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
                    for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                        if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                            boolean readsUserField = false;
                            boolean readsLockObj = false;
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    userConfigDesc, m.name, new String[0], null)) {
                                if (tlUserDescForPrem.equals(rf.typeDesc)) readsUserField = true;
                                else if ("Ljava/lang/Object;".equals(rf.typeDesc)) readsLockObj = true;
                            }
                            if (readsUserField && !readsLockObj) {
                                ctx.addMethod("UserConfig", "isPremium", m.name);
                                break;
                            }
                        }
                    }
                }
                String resolvedUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
                if (!MappingContext.hasFieldNamed(scanner, resolvedUserDesc, "phone")) {
                    TgnetMappingResolver.resolveUserStringFields(ctx, scanner, resolvedUserDesc);
                }
                TgnetMappingResolver.resolveUserContactFields(ctx, scanner, resolvedUserDesc);
            }

            String msgStorageDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "DELETE FROM media_counts_v2");
            if (msgStorageDesc != null) {
                ctx.addClass(ClassNames.MESSAGES_STORAGE, msgStorageDesc);
                ctx.addMethod("MessagesStorage", "getInstance",
                        MappingContext.hasMethodNamed(scanner, msgStorageDesc, "getInstance")
                                ? "getInstance"
                                : scanner.findSingleMethod(msgStorageDesc, true, msgStorageDesc, "I"));
                ctx.addMethod("MessagesStorage", "getDatabase",
                        MappingContext.hasMethodNamed(scanner, msgStorageDesc, "getDatabase")
                                ? "getDatabase"
                                : scanner.findSingleMethod(msgStorageDesc, false, "Lorg/telegram/SQLite/SQLiteDatabase;"));
                String dbField = CorePrivacyAndStorageMappingResolver.resolveMessagesStorageDatabaseField(scanner, msgStorageDesc);
                if (dbField != null) {
                    ctx.addField("MessagesStorage", "database", dbField);
                }
                ctx.addMethod("MessagesStorage", "markMessagesAsDeleted",
                        MappingContext.hasMethodNamed(scanner, msgStorageDesc, "markMessagesAsDeleted")
                                ? "markMessagesAsDeleted"
                                : scanner.findSingleMethod(msgStorageDesc, false, "Ljava/util/ArrayList;",
                                "J", "Ljava/util/ArrayList;", "Z", "Z", "I", "I"));
                String markMaxId = null;
                int markMaxIdCount = 0;
                for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 4
                            && "J".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                            && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])
                            && m.getInsnsSize() <= 60) {
                        markMaxId = m.name;
                        markMaxIdCount++;
                    }
                }
                if (markMaxIdCount == 1 && markMaxId != null) {
                    ctx.addMethod("MessagesStorage", "markMessagesAsDeletedMaxId", markMaxId);
                }
                CorePrivacyAndStorageMappingResolver.resolveMessagesStorageSecretMediaCleanup(ctx, scanner, msgStorageDesc);
                String tlMsgsDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_MESSAGES);
                if (!MappingContext.hasClass(scanner, tlMsgsDesc) && tlObjectDesc != null) {
                    final String tlObjForMsgs = tlObjectDesc;
                    String resolvedMsgsSuper = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                        if (!scanner.isSubclassOf(desc, tlObjForMsgs)) return false;
                        for (DexScanner.MethodInfo m : methods) {
                            if (m.codeOff == 0) continue;
                            if (m.containsConstInt(0x8c718e87) || m.containsConstInt(0xc776ba4e)) {
                                String sup = scanner.getSuperClass(desc);
                                return sup != null && !tlObjForMsgs.equals(sup) && scanner.isSubclassOf(sup, tlObjForMsgs);
                            }
                        }
                        return false;
                    });
                    if (resolvedMsgsSuper != null) {
                        String sup = scanner.getSuperClass(resolvedMsgsSuper);
                        if (sup != null) {
                            tlMsgsDesc = sup;
                            ctx.addClass(ClassNames.TL_MESSAGES_MESSAGES, tlMsgsDesc);
                        }
                    }
                }
                DexScanner.MethodInfo bestPutMsgs = null;
                boolean rawPutMsgs = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && !m.name.startsWith("lambda$")) {
                        for (String p : m.paramDescs) {
                            if (tlMsgsDesc.equals(p)) {
                                if ("putMessages".equals(m.name)) {
                                    bestPutMsgs = m;
                                    rawPutMsgs = true;
                                    break;
                                }
                                if (!rawPutMsgs && (bestPutMsgs == null || m.getInsnsSize() > bestPutMsgs.getInsnsSize())) {
                                    bestPutMsgs = m;
                                }
                                break;
                            }
                        }
                    }
                }
                if (bestPutMsgs != null) {
                    ctx.addMethod("MessagesStorage", "putMessages", bestPutMsgs.name);
                    String resolvedTlMsgsDesc = tlMsgsDesc;
                    if (!MappingContext.hasClass(scanner, tlMsgsDesc) && bestPutMsgs.paramDescs.length > 0 && bestPutMsgs.paramDescs[0].startsWith("L")) {
                        resolvedTlMsgsDesc = bestPutMsgs.paramDescs[0];
                        ctx.addClass(ClassNames.TL_MESSAGES_MESSAGES, resolvedTlMsgsDesc);
                    }
                    if (!MappingContext.hasFieldNamed(scanner, resolvedTlMsgsDesc, "messages")) {
                        final String baseMsgsDesc = resolvedTlMsgsDesc;
                        String[] foundMsgsFld = new String[1];
                        scanner.findClassByPredicate(null, (d, fs, ms) -> {
                            if (!baseMsgsDesc.equals(scanner.getSuperClass(d)) && !baseMsgsDesc.equals(d)) return false;
                            for (DexScanner.MethodInfo sm : ms) {
                                if (!sm.isStatic && "V".equals(sm.returnDesc) && sm.paramDescs.length == 1 && sm.getInsnsSize() > 20) {
                                    List<String> arrReads = new ArrayList<>();
                                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(d, sm.name, sm.paramDescs, baseMsgsDesc)) {
                                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && !arrReads.contains(rf.name)) {
                                            arrReads.add(rf.name);
                                        }
                                    }
                                    if (arrReads.size() >= 2) {
                                        foundMsgsFld[0] = arrReads.get(0);
                                        return true;
                                    }
                                }
                            }
                            return false;
                        });
                        if (foundMsgsFld[0] == null) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    msgStorageDesc, bestPutMsgs.name, bestPutMsgs.paramDescs, baseMsgsDesc)) {
                                if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                                    foundMsgsFld[0] = rf.name;
                                    break;
                                }
                            }
                        }
                        if (foundMsgsFld[0] != null) {
                            ctx.addField("TLRPC$messages_Messages", "messages", foundMsgsFld[0]);
                        }
                    }
                }
                CorePrivacyAndStorageMappingResolver.resolveDispatchQueueAndStorageQueue(ctx, scanner, msgStorageDesc);
            }

            msgCtrlDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "telegramAntispamUserId");
            if (msgCtrlDesc != null) {
                ctx.addClass(ClassNames.MESSAGES_CONTROLLER, msgCtrlDesc);
                ctx.addMethod("MessagesController", "getInstance",
                        MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getInstance")
                                ? "getInstance"
                                : scanner.findSingleMethod(msgCtrlDesc, true, msgCtrlDesc, "I"));
                if (msgStorageDesc != null) {
                    String getMs = MappingContext.hasMethodNamed(scanner, baseControllerDesc, "getMessagesStorage")
                            || MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getMessagesStorage")
                            ? "getMessagesStorage"
                            : scanner.findSingleMethod(baseControllerDesc, false, msgStorageDesc);
                    if (getMs == null) {
                        getMs = scanner.findSingleMethod(msgCtrlDesc, false, msgStorageDesc);
                    }
                    if (getMs != null) {
                        ctx.addMethod("MessagesController", "getMessagesStorage", getMs);
                    }
                }
                String tlUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
                if (tgnetObfuscated && tlObjectDesc != null) {
                    String bestChatMeth = null;
                    String bestChatDesc = null;
                    int bestChatFields = 0;
                    for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                        if (!m.isStatic && m.paramDescs.length == 1
                                && "Ljava/lang/Long;".equals(m.paramDescs[0])
                                && !m.returnDesc.equals(tlUserDesc)
                                && scanner.isSubclassOf(m.returnDesc, tlObjectDesc)) {
                            int fCnt = scanner.getFields(m.returnDesc).size();
                            if (fCnt >= 40 && fCnt > bestChatFields) {
                                bestChatFields = fCnt;
                                bestChatMeth = m.name;
                                bestChatDesc = m.returnDesc;
                            }
                        }
                    }
                    if (bestChatDesc != null) {
                        ctx.addClass(ClassNames.TLRPC_CHAT, bestChatDesc);
                        ctx.addMethod("MessagesController", "getChat", bestChatMeth);
                    }
                }
                String tlChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
                if (tgnetObfuscated) {
                    TgnetMappingResolver.resolveObfuscatedChatFlags(ctx, scanner);
                }
                String isChatNoForwardsM = scanner.findSingleMethod(msgCtrlDesc, false, "Z", tlChatDesc);
                if (isChatNoForwardsM == null) {
                    isChatNoForwardsM = CorePrivacyAndStorageMappingResolver.resolveIsChatNoForwards(ctx, scanner, msgCtrlDesc, tlChatDesc);
                }
                ctx.addMethod("MessagesController", "isChatNoForwards", isChatNoForwardsM);
                if (!ctx.methodMap.containsKey("MessagesController#getChat")) {
                    String getChatBoxed = scanner.findSingleMethod(msgCtrlDesc, false, tlChatDesc, "Ljava/lang/Long;");
                    if (getChatBoxed != null) {
                        ctx.addMethod("MessagesController", "getChat", getChatBoxed);
                    } else {
                        String getChatPrim = scanner.findSingleMethod(msgCtrlDesc, false, tlChatDesc, "J");
                        if (getChatPrim != null) {
                            ctx.addMethod("MessagesController", "getChat", getChatPrim);
                        }
                    }
                }
                String getUserBoxed = scanner.findSingleMethod(msgCtrlDesc, false, tlUserDesc, "Ljava/lang/Long;");
                if (getUserBoxed != null) {
                    ctx.addMethod("MessagesController", "getUser", getUserBoxed);
                } else {
                    String getUserPrim = scanner.findSingleMethod(msgCtrlDesc, false, tlUserDesc, "J");
                    if (getUserPrim != null) {
                        ctx.addMethod("MessagesController", "getUser", getUserPrim);
                    }
                }
                String inputUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_INPUT_USER);
                if (MappingContext.hasClass(scanner, inputUserDesc) && MappingContext.hasClass(scanner, tlUserDesc)) {
                    String getInputUserM = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                        if (!m.isStatic && inputUserDesc.equals(m.returnDesc)
                                && m.paramDescs.length == 1 && tlUserDesc.equals(m.paramDescs[0])) {
                            if ("getInputUser".equals(m.name)) {
                                getInputUserM = m.name;
                                break;
                            }
                            if (getInputUserM == null) {
                                getInputUserM = m.name;
                            }
                        }
                    }
                    if (getInputUserM != null) {
                        ctx.addMethod("MessagesController", "getInputUser", getInputUserM);
                    }
                }
                String userFullDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER_FULL);
                if (!MappingContext.hasClass(scanner, userFullDesc)) {
                    String resolvedUf = TgnetMappingResolver.resolveObfuscatedUserFull(
                            ctx, scanner, msgCtrlDesc, tlObjectDesc);
                    if (resolvedUf != null) {
                        userFullDesc = resolvedUf;
                    }
                }
                String getUserFullM = null;
                String isUserNoForwardsM = null;
                if (MappingContext.hasClass(scanner, userFullDesc)) {
                    getUserFullM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getUserFull")
                            ? "getUserFull"
                            : scanner.findSingleMethod(msgCtrlDesc, false, userFullDesc, "J");
                    if (getUserFullM != null) {
                        ctx.addMethod("MessagesController", "getUserFull", getUserFullM);
                    }
                    isUserNoForwardsM = CorePrivacyAndStorageMappingResolver.resolveIsUserNoForwards(ctx, scanner, msgCtrlDesc, userFullDesc);
                    if (isUserNoForwardsM != null) {
                        ctx.addMethod("MessagesController", "isUserNoForwards", isUserNoForwardsM);
                    }
                }
                resolveContactsController(ctx, scanner, msgCtrlDesc);
                TgnetMappingResolver.resolveGroupAdminMetadata(
                        ctx, scanner, msgCtrlDesc, chatActDesc, ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT));
                String isPeerNoForwardsM = CorePrivacyAndStorageMappingResolver.resolveIsPeerNoForwards(
                        scanner, msgCtrlDesc, isChatNoForwardsM, isUserNoForwardsM, getUserFullM);
                if (isPeerNoForwardsM != null) {
                    ctx.addMethod("MessagesController", "isPeerNoForwards", isPeerNoForwardsM);
                }
                ctx.addMethod("MessagesController", "processUpdateArray",
                        MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "processUpdateArray")
                                ? "processUpdateArray"
                                : scanner.findSingleMethod(msgCtrlDesc, false, "Z",
                                "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Z", "I"));
                String deleteMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "deleteMessages")
                        ? "deleteMessages"
                        : scanner.findSingleMethod(msgCtrlDesc, false, "V",
                        "Ljava/util/ArrayList;", "Ljava/util/ArrayList;",
                        tlEncChatDesc,
                        "J", "Z", "I", "Z", "J", tlObjectDesc, "I", "Z", "I");
                if (deleteMeth == null) {
                    DexScanner.MethodInfo bestDel = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 12 && m.paramDescs.length <= 15
                                && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                                && "Ljava/util/ArrayList;".equals(m.paramDescs[1])
                                && "J".equals(m.paramDescs[3]) && "Z".equals(m.paramDescs[4])
                                && "I".equals(m.paramDescs[5]) && "Z".equals(m.paramDescs[6])
                                && "J".equals(m.paramDescs[7])
                                && (tlObjectDesc.equals(m.paramDescs[8]) || tgnetObfuscated)
                                && "I".equals(m.paramDescs[9]) && "Z".equals(m.paramDescs[10])
                                && "I".equals(m.paramDescs[11])) {
                            if (bestDel == null || m.getInsnsSize() > bestDel.getInsnsSize()) {
                                bestDel = m;
                            }
                        }
                    }
                    if (bestDel != null) {
                        deleteMeth = bestDel.name;
                        if (tgnetObfuscated && !ctx.classMap.containsKey(ClassNames.TLRPC_ENCRYPTED_CHAT)) {
                            ctx.addClass(ClassNames.TLRPC_ENCRYPTED_CHAT, bestDel.paramDescs[2]);
                        }
                    }
                }
                ctx.addMethod("MessagesController", "deleteMessages", deleteMeth);
                String inputPeerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
                String deleteDialog7 = scanner.findSingleMethod(msgCtrlDesc, false, "V",
                        "J", "I", "I", "I", "Z", inputPeerDesc, "J");
                if (deleteDialog7 != null) {
                    ctx.addMethod("MessagesController", "deleteDialog7", deleteDialog7);
                }
                String procDiff = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "processNewDifferenceParams")
                        ? "processNewDifferenceParams"
                        : scanner.findMethodByString(msgCtrlDesc, "APPLY PTS", false, "V", "I", "I", "I");
                if (procDiff == null) {
                    procDiff = scanner.findMethodByString(msgCtrlDesc, "APPLY PTS", false, "V", "I", "I", "I", "I");
                }
                if (procDiff != null) {
                    ctx.addMethod("MessagesController", "processNewDifferenceParams", procDiff);
                }
                String inputChanDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputChannel");
                String chatDescResolved = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
                String inputChanChat = scanner.findSingleMethod(msgCtrlDesc, true, inputChanDesc, chatDescResolved);
                if (inputChanChat != null) {
                    ctx.addMethod("MessagesController", "getInputChannel", inputChanChat);
                } else {
                    ctx.addMethod("MessagesController", "getInputChannel",
                            scanner.findSingleMethod(msgCtrlDesc, true, inputChanDesc, "J"));
                }
                String resolvedIpDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
                String getIpMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getInputPeer")
                        ? "getInputPeer"
                        : scanner.findSingleMethod(msgCtrlDesc, false, resolvedIpDesc, "J");
                if (getIpMeth != null) {
                    ctx.addMethod("MessagesController", "getInputPeer", getIpMeth);
                }
                String resolvedEncChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_ENCRYPTED_CHAT);
                String getEncChatMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getEncryptedChat")
                        ? "getEncryptedChat"
                        : scanner.findSingleMethod(msgCtrlDesc, false, resolvedEncChatDesc, "Ljava/lang/Integer;");
                if (getEncChatMeth == null) {
                    getEncChatMeth = scanner.findSingleMethod(msgCtrlDesc, false, resolvedEncChatDesc, "I");
                }
                if (getEncChatMeth != null) {
                    ctx.addMethod("MessagesController", "getEncryptedChat", getEncChatMeth);
                }
                String dialogMsgsByIds = MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "dialogMessagesByIds")
                        ? "dialogMessagesByIds"
                        : scanner.findSingleField(msgCtrlDesc, false, "Landroid/util/SparseArray;");
                if (dialogMsgsByIds == null && deleteMeth != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, deleteMeth, null, msgCtrlDesc)) {
                        if ("Landroid/util/SparseArray;".equals(rf.typeDesc)) {
                            dialogMsgsByIds = rf.name;
                            break;
                        }
                    }
                }
                ctx.addField("MessagesController", "dialogMessagesByIds", dialogMsgsByIds);

                // Identify LongSparseArray type and dialogMessage field (raw check -> 2-arg delete helper -> deleteMessages read)
                TgnetMappingResolver.resolveDialogMessageField(ctx, scanner, msgCtrlDesc, deleteMeth);

                TgnetMappingResolver.resolveMessagesControllerExtras(ctx, scanner, msgCtrlDesc);
                TgnetMappingResolver.resolvePinnedDialogsMappings(ctx, scanner, msgCtrlDesc, msgStorageDesc);
                CorePrivacyAndStorageMappingResolver.resolveBlockedPeersField(ctx, scanner, msgCtrlDesc);
                if (tlObjectDesc != null) {
                    String getUserOrChat = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getUserOrChat")
                            ? "getUserOrChat"
                            : scanner.findSingleMethod(msgCtrlDesc, false, tlObjectDesc, "Ljava/lang/String;");
                    if (getUserOrChat != null) {
                        ctx.addMethod("MessagesController", "getUserOrChat", getUserOrChat);
                    }
                }
                if (chatActDesc != null) {
                    String jumpToDate = CorePrivacyAndStorageMappingResolver.resolveJumpToDateMethod(scanner, chatActDesc, msgCtrlDesc);
                    if (jumpToDate != null) {
                        ctx.addMethod("ChatActivity", "jumpToDate", jumpToDate);
                    }
                }
                for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
                    boolean sigOk = ("J".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]) && "I".equals(m.paramDescs[2]))
                            || ("J".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2]))
                            || ("I".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2]));
                    if (sigOk && m.containsConstInt(Integer.MIN_VALUE)) {
                        ctx.addMethod("MessagesController", "markMessageAsRead", m.name);
                        break;
                    }
                }
            }

            String fileLoaderDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "create load operation fileName=");
            if (fileLoaderDesc != null) {
                ctx.addClass(ClassNames.FILE_LOADER, fileLoaderDesc);
                ctx.addMethod("FileLoader", "getInstance",
                        scanner.findSingleMethod(fileLoaderDesc, true, fileLoaderDesc, "I"));
                DexScanner.MethodInfo bestGetDir = null;
                String imgLocDesc = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(fileLoaderDesc)) {
                    if ("Ljava/io/File;".equals(m.returnDesc) && m.paramDescs.length == 1
                            && tlMessageDesc.equals(m.paramDescs[0])) {
                        ctx.addMethod("FileLoader", "getPathToMessage", m.name);
                    } else if ("Ljava/io/File;".equals(m.returnDesc) && m.paramDescs.length == 1
                            && tlObjectDesc.equals(m.paramDescs[0])) {
                        ctx.addMethod("FileLoader", "getPathToAttach", m.name);
                    } else if (m.isStatic && "Ljava/io/File;".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "I".equals(m.paramDescs[0])) {
                        if (bestGetDir == null || m.getInsnsSize() > bestGetDir.getInsnsSize()) {
                            bestGetDir = m;
                        }
                    } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                            && (ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Document").equals(m.paramDescs[0])
                                || "Lorg/telegram/tgnet/TLRPC$Document;".equals(m.paramDescs[0]))
                            && "Ljava/lang/Object;".equals(m.paramDescs[1])
                            && "I".equals(m.paramDescs[2]) && "I".equals(m.paramDescs[3])) {
                        ctx.addMethod("FileLoader", "loadFileDocument", m.name);
                    } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 5
                            && m.paramDescs[0].startsWith("L")
                            && !m.paramDescs[0].startsWith("Ljava/")
                            && !m.paramDescs[0].startsWith("Landroid/")
                            && "Ljava/lang/Object;".equals(m.paramDescs[1])
                            && "Ljava/lang/String;".equals(m.paramDescs[2])
                            && "I".equals(m.paramDescs[3]) && "I".equals(m.paramDescs[4])) {
                        ctx.addMethod("FileLoader", "loadFileImage", m.name);
                        imgLocDesc = m.paramDescs[0];
                    }
                }
                if (bestGetDir != null) {
                    ctx.addMethod("FileLoader", "getDirectory", bestGetDir.name);
                    String mediaDirsField = null;
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                            fileLoaderDesc, bestGetDir.name, bestGetDir.paramDescs, fileLoaderDesc)) {
                        if ("Landroid/util/SparseArray;".equals(rf.typeDesc)) {
                            mediaDirsField = rf.name;
                            break;
                        }
                    }
                    if (mediaDirsField == null) {
                        mediaDirsField = scanner.findSingleField(fileLoaderDesc, true, "Landroid/util/SparseArray;");
                    }
                    if (mediaDirsField != null) {
                        ctx.addField("FileLoader", "mediaDirs", mediaDirsField);
                    }
                }
                CoreMediaMappingResolver.resolveImageLoaderAndMediaController(ctx, scanner);
                if (imgLocDesc != null) {
                    ctx.addClass(ClassNames.IMAGE_LOCATION, imgLocDesc);
                    String getLocalFile = scanner.findSingleMethod(fileLoaderDesc, false, "Ljava/io/File;", imgLocDesc);
                    if (getLocalFile != null) {
                        ctx.addMethod("FileLoader", "getLocalFile", getLocalFile);
                    }
                    String photoSizeDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_PHOTO_SIZE);
                    String photoDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_PHOTO);
                    String getForPhoto = scanner.findSingleMethod(imgLocDesc, true, imgLocDesc,
                            photoSizeDesc, photoDesc);
                    if (getForPhoto == null && (!"Lorg/telegram/tgnet/TLRPC$PhotoSize;".equals(photoSizeDesc)
                            || !"Lorg/telegram/tgnet/TLRPC$Photo;".equals(photoDesc))) {
                        getForPhoto = scanner.findSingleMethod(imgLocDesc, true, imgLocDesc,
                                "Lorg/telegram/tgnet/TLRPC$PhotoSize;", "Lorg/telegram/tgnet/TLRPC$Photo;");
                    }
                    if (getForPhoto == null) {
                        for (DexScanner.MethodInfo im : scanner.getMethods(imgLocDesc)) {
                            if (im.isStatic && imgLocDesc.equals(im.returnDesc) && im.paramDescs.length == 2
                                    && im.paramDescs[0].startsWith("L") && im.paramDescs[1].startsWith("L")
                                    && scanner.getFields(im.paramDescs[0]).size() >= 3
                                    && scanner.getFields(im.paramDescs[1]).size() >= 6) {
                                getForPhoto = im.name;
                                break;
                            }
                        }
                    }
                    if (getForPhoto != null) {
                        ctx.addMethod("ImageLocation", "getForPhoto", getForPhoto);
                    }
                }
            }

            // SendMessagesHelper, SendMessageParams, SendingMediaInfo, AccountInstance
            CoreMediaMappingResolver.resolveSendMessagesHelper(ctx, scanner, baseControllerDesc);
            CorePrivacyAndStorageMappingResolver.resolveVoIPHelper(ctx, scanner);

            String notifCtrlDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "show extra notifications chatId ");
            if (notifCtrlDesc != null) {
                ctx.addClass(ClassNames.NOTIFICATIONS_CONTROLLER, notifCtrlDesc);
                String lsaDesc = ctx.classMap.get(ClassNames.LONG_SPARES_ARRAY) != null
                        ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.LONG_SPARES_ARRAY))
                        : null;
                if (lsaDesc != null) {
                    ctx.addMethod("NotificationsController", "removeDeletedMessagesFromNotifications",
                            scanner.findSingleMethod(notifCtrlDesc, false, "V", lsaDesc, "Z"));
                }
                String processNewMsgs = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, "processNewMessages")
                        ? "processNewMessages"
                        : scanner.findSingleMethod(notifCtrlDesc, false, "V",
                        "Ljava/util/ArrayList;", "Z", "Z", "Ljava/util/concurrent/CountDownLatch;");
                if (processNewMsgs == null) {
                    // 5-arg variant (e.g. MomoGram)
                    for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
                        if (!nm.isStatic && "V".equals(nm.returnDesc) && nm.paramDescs.length == 5
                                && "Ljava/util/ArrayList;".equals(nm.paramDescs[0])
                                && "Z".equals(nm.paramDescs[1])
                                && "Z".equals(nm.paramDescs[2])
                                && "Ljava/util/concurrent/CountDownLatch;".equals(nm.paramDescs[3])) {
                            processNewMsgs = nm.name;
                            break;
                        }
                    }
                }
                if (processNewMsgs != null) {
                    ctx.addMethod("NotificationsController", "processNewMessages", processNewMsgs);
                }

                // showOrUpdateNotification: (Z)V or (Z,Z)V (XPlus) with largest insns >= 2000
                DexScanner.MethodInfo showOrUpd = null;
                for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
                    if (nm.isStatic || !"V".equals(nm.returnDesc) || nm.getInsnsSize() < 2000) continue;
                    boolean sig1 = nm.paramDescs.length == 1 && "Z".equals(nm.paramDescs[0]);
                    boolean sig2 = nm.paramDescs.length == 2 && "Z".equals(nm.paramDescs[0]) && "Z".equals(nm.paramDescs[1]);
                    if ((sig1 || sig2) && (showOrUpd == null || nm.getInsnsSize() > showOrUpd.getInsnsSize())) {
                        showOrUpd = nm;
                    }
                }
                if (showOrUpd != null) {
                    ctx.addMethod("NotificationsController", "showOrUpdateNotification", showOrUpd.name);
                    String pushMsgsField = MappingContext.hasFieldNamed(scanner, notifCtrlDesc, "pushMessages")
                            ? "pushMessages" : null;
                    if (pushMsgsField == null) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                notifCtrlDesc, showOrUpd.name, showOrUpd.paramDescs, notifCtrlDesc)) {
                            if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                                pushMsgsField = rf.name;
                                break;
                            }
                        }
                    }
                    if (pushMsgsField != null) {
                        ctx.addField("NotificationsController", "pushMessages", pushMsgsField);
                    }
                }

                // removeNotificationsForDialog: (J)V with 10..80 insns
                String rmForDialog = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, "removeNotificationsForDialog")
                        ? "removeNotificationsForDialog" : null;
                if (rmForDialog == null) {
                    for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
                        if (!nm.isStatic && "V".equals(nm.returnDesc)
                                && nm.paramDescs.length == 1 && "J".equals(nm.paramDescs[0])
                                && nm.getInsnsSize() >= 10 && nm.getInsnsSize() <= 80) {
                            // Verify it invokes notification manager / cancel or posts to notificationsQueue
                            rmForDialog = nm.name;
                            break;
                        }
                    }
                }
                if (rmForDialog != null) {
                    ctx.addMethod("NotificationsController", "removeNotificationsForDialog", rmForDialog);
                }
            }

            String downloadCtrlDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", baseControllerDesc, "mobilePreset");
            if (downloadCtrlDesc != null) {
                ctx.addClass(ClassNames.DOWNLOAD_CONTROLLER, downloadCtrlDesc);
                if (msgObjDesc != null) {
                    String canDlObj = MappingContext.hasMethodNamed(scanner, downloadCtrlDesc, "canDownloadMedia")
                            ? "canDownloadMedia"
                            : scanner.findSingleMethod(downloadCtrlDesc, false, "Z", msgObjDesc);
                    if (canDlObj != null) {
                        ctx.addMethod("DownloadController", "canDownloadMediaObj", canDlObj);
                    }
                }
                if (tlMessageDesc != null) {
                    String canDlMsg = MappingContext.hasMethodNamed(scanner, downloadCtrlDesc, "canDownloadMedia")
                            ? "canDownloadMedia"
                            : scanner.findSingleMethod(downloadCtrlDesc, false, "I", tlMessageDesc);
                    if (canDlMsg != null) {
                        ctx.addMethod("DownloadController", "canDownloadMediaMsg", canDlMsg);
                    }
                }
            }

            CorePrivacyAndStorageMappingResolver.resolveTranslateController(ctx, scanner, baseControllerDesc, msgObjDesc, userConfigDesc);
        }

        // 4. Other core messenger & UI classes
        String localeCtrlDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", null, "LanguageName");
        if (localeCtrlDesc != null) {
            ctx.addClass(ClassNames.LOCALE_CONTROLLER, localeCtrlDesc);
            String localeGetInst = scanner.findSingleMethod(localeCtrlDesc, true, localeCtrlDesc);
            ctx.addMethod("LocaleController", "getInstance", localeGetInst);

            // LocaleController#getString: static (I) -> String (delegates to 2-arg getString(String, int) or (int, String))
            String localeGetString = null;
            String localeGetStringByKey = null;
            DexScanner.MethodInfo bestLocaleGetString = null;
            String bestTwoArgGetString = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                if (!m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])
                        || m.name.startsWith("lambda$")) {
                    continue;
                }
                String twoArgTarget = null;
                if (m.getInsnsSize() > 0) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            localeCtrlDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                        if ("Ljava/lang/String;".equals(ref.returnDesc) && ref.paramDescs.length == 2
                                && (("I".equals(ref.paramDescs[0]) && "Ljava/lang/String;".equals(ref.paramDescs[1]))
                                || ("Ljava/lang/String;".equals(ref.paramDescs[0]) && "I".equals(ref.paramDescs[1])))) {
                            twoArgTarget = ref.name;
                            break;
                        }
                    }
                }
                if ("getString".equals(m.name)) {
                    localeGetString = m.name;
                    localeGetStringByKey = twoArgTarget != null ? twoArgTarget : "getString";
                    break;
                }
                if (twoArgTarget != null && (bestLocaleGetString == null
                        || m.getInsnsSize() < bestLocaleGetString.getInsnsSize())) {
                    bestLocaleGetString = m;
                    bestTwoArgGetString = twoArgTarget;
                }
            }
            if (localeGetString == null && bestLocaleGetString != null) {
                localeGetString = bestLocaleGetString.name;
                localeGetStringByKey = bestTwoArgGetString;
            }
            ctx.addMethod("LocaleController", "getString", localeGetString);
            if (localeGetStringByKey != null) {
                ctx.addMethod("LocaleController", "getStringByKey", localeGetStringByKey);
            }
            String isRtlField = scanner.findSingleField(localeCtrlDesc, true, "Z");
            if (isRtlField == null && chatActDesc != null) {
                Map<String, Integer> rtlReads = new HashMap<>();
                for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(chatActDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            Integer c = rtlReads.get(rf.name);
                            rtlReads.put(rf.name, c == null ? 1 : c + 1);
                        }
                    }
                }
                int bestCount = 0;
                for (Map.Entry<String, Integer> e : rtlReads.entrySet()) {
                    if (e.getValue() > bestCount) {
                        bestCount = e.getValue();
                        isRtlField = e.getKey();
                    }
                }
            }
            ctx.addField("LocaleController", "isRTL", isRtlField);
            String getCurLocale = scanner.findSingleMethod(localeCtrlDesc, false, "Ljava/util/Locale;");
            if (getCurLocale != null) {
                ctx.addMethod("LocaleController", "getCurrentLocale", getCurLocale);
            }
            String curLocaleField = null;
            if (getCurLocale != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        localeCtrlDesc, getCurLocale, new String[0], localeCtrlDesc)) {
                    if ("Ljava/util/Locale;".equals(rf.typeDesc)) {
                        curLocaleField = rf.name;
                        break;
                    }
                }
            }
            if (curLocaleField == null) {
                curLocaleField = scanner.findSingleField(localeCtrlDesc, false, "Ljava/util/Locale;");
            }
            if (curLocaleField == null) {
                Map<String, Integer> localeReads = new HashMap<>();
                for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                    if (m.isStatic || m.codeOff == 0) continue;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            localeCtrlDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                        if ("Ljava/util/Locale;".equals(rf.typeDesc)) {
                            localeReads.put(rf.name, localeReads.getOrDefault(rf.name, 0) + 1);
                        }
                    }
                }
                int bestReads = 0;
                for (Map.Entry<String, Integer> e : localeReads.entrySet()) {
                    if (e.getValue() > bestReads) {
                        bestReads = e.getValue();
                        curLocaleField = e.getKey();
                    }
                }
            }
            ctx.addField("LocaleController", "currentLocale", curLocaleField);
            String fmtShort = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "I", "[I");
            if (fmtShort == null) {
                fmtShort = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "[I", "I");
            }
            ctx.addMethod("LocaleController", "formatShortNumber", fmtShort);

            for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                if (m.isStatic && "Ljava/lang/String;".equals(m.returnDesc)
                        && m.paramDescs.length == 2 && "J".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                        && m.usesString(" ") && m.usesString("LOC_ERR")) {
                    ctx.addMethod("LocaleController", "formatYearMont", m.name);
                    break;
                }
            }

            String fastDateFmtDesc = "Lorg/telegram/messenger/time/FastDateFormat;";
            String fmtDay = scanner.findMethodByString(localeCtrlDesc, "formatterDay24H", false, fastDateFmtDesc);
            String fmtDaySec = scanner.findMethodByString(localeCtrlDesc, "formatterDayWithSeconds24H", false, fastDateFmtDesc);
            if (fmtDay == null || fmtDaySec == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 0 && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                        if (fmtDay == null && m.usesString("formatterDay24H")) {
                            fmtDay = m.name;
                            fastDateFmtDesc = m.returnDesc;
                        } else if (fmtDaySec == null && m.usesString("formatterDayWithSeconds24H")) {
                            fmtDaySec = m.name;
                            fastDateFmtDesc = m.returnDesc;
                        }
                    }
                }
            }
            if (fmtDay != null) {
                ctx.addMethod("LocaleController", "getFormatterDay", fmtDay);
            }
            if (fmtDaySec != null) {
                ctx.addMethod("LocaleController", "getFormatterDayWithSeconds", fmtDaySec);
            }
            if ((fmtDay != null || fmtDaySec != null) && !scanner.getMethods(fastDateFmtDesc).isEmpty()) {
                ctx.addClass(ClassNames.FAST_DATE_FORMAT, fastDateFmtDesc);
                String fmtMeth = scanner.findSingleMethod(fastDateFmtDesc, false, "Ljava/lang/String;", "J");
                if (fmtMeth != null) {
                    ctx.addMethod("FastDateFormat", "format", fmtMeth);
                }
            }
        }

        StoriesMappingResolver.resolveStoryItemHolder(ctx, scanner);
        ProfileMappingResolver.resolveProfileActivity(ctx, scanner, msgCtrlDesc);
        ProfileMappingResolver.resolveProfileIdDc(ctx, scanner);
        UiMappingResolver.resolveDialogsActivityProxy(ctx, scanner, baseFragmentDesc, actionBarDesc, chatActDesc);
        CoreChatCellMappingResolver.resolveDialogCell(ctx, scanner, msgObjDesc);
        UiMappingResolver.resolveMainTabs(ctx, scanner, userConfigDesc);
        StoriesMappingResolver.resolveStoriesController(ctx, scanner);
        StoriesMappingResolver.resolveStoryPostingGuard(ctx, scanner);

        String sharedConfigDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", null, "mainconfig", "saveIncomingPhotos");
        if (sharedConfigDesc != null) {
            ctx.addClass(ClassNames.SHARED_CONFIG, sharedConfigDesc);
            CorePrivacyAndStorageMappingResolver.resolveSharedConfigUpdate(ctx, scanner, sharedConfigDesc, launchActDesc);
            CorePrivacyAndStorageMappingResolver.resolveSharedConfigProxy(ctx, scanner, sharedConfigDesc);
        }
        CoreLiquidGlassMappingResolver.resolveLiquidGlass(ctx, scanner, sharedConfigDesc);

        String browserDesc = scanner.findClassByStrings(null, null,
                "com.android.browser.application_id", "android.intent.category.BROWSABLE");
        if (browserDesc != null) {
            ctx.addClass(ClassNames.BROWSER, browserDesc);
            String openUrlMeth = null;
            Map<String, Integer> csVoidCounts = new HashMap<>();
            List<String> csVoidNames = new ArrayList<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(browserDesc)) {
                if (m.isStatic && ("V".equals(m.returnDesc) || "Z".equals(m.returnDesc)) && m.paramDescs.length >= 2
                        && "Landroid/content/Context;".equals(m.paramDescs[0])
                        && ("Ljava/lang/String;".equals(m.paramDescs[1]) || "Landroid/net/Uri;".equals(m.paramDescs[1]))) {
                    csVoidCounts.put(m.name, csVoidCounts.getOrDefault(m.name, 0) + 1);
                    if ("V".equals(m.returnDesc) && m.paramDescs.length == 2 && "Ljava/lang/String;".equals(m.paramDescs[1])) {
                        if ("openUrl".equals(m.name)) {
                            openUrlMeth = m.name;
                            break;
                        }
                        csVoidNames.add(m.name);
                    }
                }
            }
            if (openUrlMeth == null && csVoidNames.size() == 1) {
                openUrlMeth = csVoidNames.get(0);
            } else if (openUrlMeth == null && !csVoidNames.isEmpty()) {
                for (String cand : csVoidNames) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            browserDesc, cand, new String[]{"Landroid/content/Context;", "Ljava/lang/String;"}, browserDesc)) {
                        if (ref.paramDescs.length >= 3
                                && "Landroid/content/Context;".equals(ref.paramDescs[0])
                                && ("Ljava/lang/String;".equals(ref.paramDescs[1]) || "Landroid/net/Uri;".equals(ref.paramDescs[1]))
                                && "Z".equals(ref.paramDescs[2]) && ref.paramDescs.length <= 4) {
                            openUrlMeth = cand;
                            break;
                        }
                    }
                    if (openUrlMeth != null) break;
                }
                if (openUrlMeth == null) {
                    int bestOverloads = 0;
                    for (String cand : csVoidNames) {
                        int cnt = csVoidCounts.getOrDefault(cand, 0);
                        if (cnt > bestOverloads) {
                            bestOverloads = cnt;
                            openUrlMeth = cand;
                        }
                    }
                }
            }
            if (openUrlMeth != null) {
                ctx.addMethod("Browser", "openUrl", openUrlMeth);
            }

            // Browser#openUrlCore (10+ param static void taking (Context, Uri, boolean, boolean, boolean, ...))
            DexScanner.MethodInfo openUrlCoreMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(browserDesc)) {
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 10
                        && "Landroid/content/Context;".equals(m.paramDescs[0])
                        && "Landroid/net/Uri;".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2])
                        && "Z".equals(m.paramDescs[3])
                        && "Z".equals(m.paramDescs[4])
                        && m.getInsnsSize() >= 500) {
                    if (openUrlCoreMethod == null || m.getInsnsSize() > openUrlCoreMethod.getInsnsSize()) {
                        openUrlCoreMethod = m;
                    }
                }
            }
            if (openUrlCoreMethod != null) {
                ctx.addMethod("Browser", "openUrlCore", openUrlCoreMethod.name);
            }

            // Browser#openInExternalBrowser (static boolean, 4 params starting (Context, String, ...), uses application_id + intent)
            String openExternalName = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(browserDesc)) {
                if (m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 4
                        && "Landroid/content/Context;".equals(m.paramDescs[0])
                        && "Ljava/lang/String;".equals(m.paramDescs[1])
                        && m.usesString("com.android.browser.application_id")
                        && m.usesString("intent")) {
                    openExternalName = m.name;
                    break;
                }
            }
            if (openExternalName != null) {
                ctx.addMethod("Browser", "openInExternalBrowser", openExternalName);
            }

            // Browser#openInTelegramBrowser: nearest preceding static call on Browser taking String (<= 4 params) before openInExternalBrowser inside openUrlCore
            if (openUrlCoreMethod != null && openExternalName != null) {
                List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                        browserDesc, openUrlCoreMethod.name, openUrlCoreMethod.paramDescs, browserDesc);
                int extIdx = -1;
                for (int i = 0; i < calls.size(); i++) {
                    if (openExternalName.equals(calls.get(i).name)) {
                        extIdx = i;
                        break;
                    }
                }
                if (extIdx > 0) {
                    for (int i = extIdx - 1; i >= 0; i--) {
                        DexScanner.MethodRef cand = calls.get(i);
                        if (cand.name.equals(openExternalName) || cand.name.equals(openUrlCoreMethod.name)) continue;
                        if (cand.paramDescs.length <= 4) {
                            boolean hasString = false;
                            for (String pd : cand.paramDescs) {
                                if ("Ljava/lang/String;".equals(pd)) {
                                    hasString = true;
                                    break;
                                }
                            }
                            if (hasString) {
                                ctx.addMethod("Browser", "openInTelegramBrowser", cand.name);
                                break;
                            }
                        }
                    }
                }
            }
        }

        String themeDesc = UiMappingResolver.findTheme(scanner);
        if (themeDesc != null) {
            ctx.addClass(ClassNames.THEME, themeDesc);
            ctx.addField("Theme", "chat_timePaint",
                    scanner.findSingleField(themeDesc, true, "Landroid/text/TextPaint;"));

            String getThemeMethod = null;
            String themeInfoDesc = null;
            for (int pass = 0; pass < 2 && getThemeMethod == null; pass++) {
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (m.isStatic && m.paramDescs.length == 1
                            && "Ljava/lang/String;".equals(m.paramDescs[0])
                            && (pass == 0
                                    ? m.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                                    : (m.returnDesc.startsWith("L")
                                        && !m.returnDesc.startsWith("Ljava/")
                                        && !m.returnDesc.startsWith("Landroid/")
                                        && "Ljava/lang/Object;".equals(scanner.getSuperClass(m.returnDesc))
                                        && scanner.getFields(m.returnDesc).size() >= 10
                                        && (scanner.findSingleMethod(themeDesc, true, "V", m.returnDesc, "Z", "Z") != null
                                            || scanner.findSingleMethod(themeDesc, true, "V", m.returnDesc, "Z", "I", "Landroid/view/View;") != null)))
                            && m.getInsnsSize() > 0 && m.getInsnsSize() < 30) {
                        getThemeMethod = m.name;
                        themeInfoDesc = m.returnDesc;
                        break;
                    }
                }
            }
            String infoIsDark = null;
            if (getThemeMethod != null && themeInfoDesc != null) {
                ctx.addMethod("Theme", "getTheme", getThemeMethod);
                String applyAnim = scanner.findSingleMethod(themeDesc, true, "V", themeInfoDesc, "Z", "I", "Landroid/view/View;");
                if (applyAnim != null) {
                    ctx.addMethod("Theme", "applyThemeAnimated", applyAnim);
                }
                String applyDirect = scanner.findSingleMethod(themeDesc, true, "V", themeInfoDesc, "Z", "Z");
                if (applyDirect != null) {
                    ctx.addMethod("Theme", "applyTheme", applyDirect);
                }
                if (MappingContext.hasZeroArgMethodNamed(scanner, themeInfoDesc, "isDark")) {
                    infoIsDark = "isDark";
                }
                if (infoIsDark == null) {
                    infoIsDark = scanner.findSingleMethod(themeInfoDesc, false, "Z");
                }
                if (infoIsDark == null) {
                    String[] noArgs = new String[0];
                    for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                        if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) continue;
                        if (m.getInsnsSize() <= 25 && !scanner.methodHasOpcode(themeDesc, m.name, noArgs, 0x97, 0xb7, 0xd7, 0xdf)) {
                            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(themeDesc, m.name, noArgs, themeInfoDesc)) {
                                if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                                    infoIsDark = ref.name;
                                    break;
                                }
                            }
                            if (infoIsDark != null) break;
                        }
                    }
                }
                if (infoIsDark != null) {
                    ctx.addMethod("ThemeInfo", "isDark", infoIsDark);
                }
            }

            String isDark = UiMappingResolver.findIsCurrentThemeDark(scanner, themeDesc, themeInfoDesc, infoIsDark);
            if (isDark != null) {
                ctx.addMethod("Theme", "isCurrentThemeDark", isDark);
            }

            // Live Telegram Theme Engine hooks (19/19 APKs verified):
            // refreshThemeColors(Z, Z)->V, applyCommonTheme()->V, getCurrentTheme()->ThemeInfo, currentColors
            String refreshColorsM = null;
            if (MappingContext.hasMethodNamed(scanner, themeDesc, "refreshThemeColors")) {
                refreshColorsM = "refreshThemeColors";
            } else {
                int bestSz = Integer.MAX_VALUE;
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                        int sz = m.getInsnsSize();
                        if (sz >= 40 && sz <= 160 && sz < bestSz) {
                            bestSz = sz;
                            refreshColorsM = m.name;
                        }
                    }
                }
            }
            if (refreshColorsM != null) {
                ctx.addMethod("Theme", "refreshThemeColors", refreshColorsM);

                String commonM = null;
                if (MappingContext.hasZeroArgMethodNamed(scanner, themeDesc, "applyCommonTheme")) {
                    commonM = "applyCommonTheme";
                } else {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            themeDesc, refreshColorsM, new String[]{"Z", "Z"}, themeDesc)) {
                        if (ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                            for (DexScanner.MethodInfo cm : scanner.getMethods(themeDesc)) {
                                if (cm.isStatic && cm.name.equals(ref.name)
                                        && cm.paramDescs.length == 0 && "V".equals(cm.returnDesc)
                                        && cm.getInsnsSize() >= 150) {
                                    commonM = cm.name;
                                    break;
                                }
                            }
                            if (commonM != null) break;
                        }
                    }
                }
                if (commonM != null) {
                    ctx.addMethod("Theme", "applyCommonTheme", commonM);
                }

                String curColorsF = null;
                if (MappingContext.hasFieldNamed(scanner, themeDesc, "currentColors")) {
                    curColorsF = "currentColors";
                } else {
                    for (DexScanner.FieldInfo fi : scanner.getWrittenStaticFieldsInMethod(
                            themeDesc, refreshColorsM, new String[]{"Z", "Z"}, themeDesc)) {
                        if ("Landroid/util/SparseIntArray;".equals(fi.typeDesc)) {
                            curColorsF = fi.name;
                            break;
                        }
                    }
                }
                if (curColorsF != null) {
                    ctx.addField("Theme", "currentColors", curColorsF);
                }

                String reloadWpM = null;
                if (MappingContext.hasMethodNamed(scanner, themeDesc, "reloadWallpaper")) {
                    reloadWpM = "reloadWallpaper";
                } else {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            themeDesc, refreshColorsM, new String[]{"Z", "Z"}, themeDesc)) {
                        if (ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])
                                && "V".equals(ref.returnDesc)) {
                            reloadWpM = ref.name;
                            break;
                        }
                    }
                }
                if (reloadWpM != null) {
                    ctx.addMethod("Theme", "reloadWallpaper", reloadWpM);
                }
            }

            // Theme.getDefaultColor(I)->I (19/19 APKs verified)
            String defColorM = null;
            if (MappingContext.hasMethodNamed(scanner, themeDesc, "getDefaultColor")) {
                defColorM = "getDefaultColor";
            } else {
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "I".equals(m.paramDescs[0])
                            && m.getInsnsSize() >= 25 && m.getInsnsSize() <= 160) {
                        boolean readsIntArr = false;
                        boolean readsSparse = false;
                        for (DexScanner.FieldInfo fi : scanner.getReadStaticFieldsInMethod(
                                themeDesc, m.name, m.paramDescs, themeDesc)) {
                            if ("[I".equals(fi.typeDesc)) readsIntArr = true;
                            if ("Landroid/util/SparseIntArray;".equals(fi.typeDesc)) readsSparse = true;
                        }
                        if (readsIntArr && readsSparse) {
                            defColorM = m.name;
                            break;
                        }
                    }
                }
            }
            if (defColorM != null) {
                ctx.addMethod("Theme", "getDefaultColor", defColorM);
            }

            // Telegram 13.4+ Theme.overrideColor(I, ResourcesProvider)->Integer (shadows currentColors!)
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (m.isStatic && "Ljava/lang/Integer;".equals(m.returnDesc)
                        && m.paramDescs.length == 2 && "I".equals(m.paramDescs[0])
                        && m.getInsnsSize() >= 100) {
                    ctx.addMethod("Theme", "overrideColor", m.name);
                    break;
                }
            }

            // Theme.getCachedWallpaper()->Drawable & getCachedWallpaperNonBlocking()->Drawable (19/19 APKs verified)
            String cachedWpM = MappingContext.hasZeroArgMethodNamed(scanner, themeDesc, "getCachedWallpaper")
                    ? "getCachedWallpaper" : null;
            String cachedWpNbM = MappingContext.hasZeroArgMethodNamed(scanner, themeDesc, "getCachedWallpaperNonBlocking")
                    ? "getCachedWallpaperNonBlocking" : null;
            if (cachedWpM == null || cachedWpNbM == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (!m.isStatic || m.paramDescs.length != 0
                            || !"Landroid/graphics/drawable/Drawable;".equals(m.returnDesc)) {
                        continue;
                    }
                    int sz = m.getInsnsSize();
                    if (cachedWpNbM == null && sz >= 3 && sz <= 12) {
                        int drawReads = 0;
                        for (DexScanner.FieldInfo fi : scanner.getReadStaticFieldsInMethod(
                                themeDesc, m.name, m.paramDescs, themeDesc)) {
                            if ("Landroid/graphics/drawable/Drawable;".equals(fi.typeDesc)) drawReads++;
                        }
                        if (drawReads >= 2) {
                            cachedWpNbM = m.name;
                        }
                    }
                    if (cachedWpM == null && sz >= 25 && sz <= 70) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                themeDesc, m.name, m.paramDescs, null)) {
                            if ("Ljava/util/concurrent/CountDownLatch;".equals(ref.ownerDesc)) {
                                cachedWpM = m.name;
                                break;
                            }
                        }
                    }
                }
            }
            if (cachedWpM != null) {
                ctx.addMethod("Theme", "getCachedWallpaper", cachedWpM);
            }
            if (cachedWpNbM != null) {
                ctx.addMethod("Theme", "getCachedWallpaperNonBlocking", cachedWpNbM);
            }

            if (themeInfoDesc != null) {
                String getCurM = null;
                if (MappingContext.hasZeroArgMethodNamed(scanner, themeDesc, "getCurrentTheme")) {
                    getCurM = "getCurrentTheme";
                } else {
                    for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                        if (m.isStatic && m.paramDescs.length == 0 && themeInfoDesc.equals(m.returnDesc)
                                && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 18) {
                            getCurM = m.name;
                            break;
                        }
                    }
                }
                if (getCurM != null) {
                    ctx.addMethod("Theme", "getCurrentTheme", getCurM);
                }
            }
        }

        // 5. Signature-based core classes (NotificationCenter, AndroidUtilities, ActionBarMenuOnItemClick)
        String notifCenterDesc = CoreMediaMappingResolver.findNotificationCenter(scanner);
        if (notifCenterDesc != null) {
            ctx.addClass(ClassNames.NOTIFICATION_CENTER, notifCenterDesc);
            String notifGetInst = scanner.findSingleMethod(notifCenterDesc, true, notifCenterDesc, "I");
            if (notifGetInst != null) {
                ctx.addMethod("NotificationCenter", "getInstance", notifGetInst);
            }
            String bestPost = null;
            int bestPostSize = -1;
            for (DexScanner.MethodInfo m : scanner.getMethods(notifCenterDesc)) {
                boolean isPostSig = !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && (("I".equals(m.paramDescs[0]) && "[Ljava/lang/Object;".equals(m.paramDescs[1]))
                            || ("[Ljava/lang/Object;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])));
                if (isPostSig) {
                    if ("postNotificationName".equals(m.name)) {
                        bestPost = m.name;
                        break;
                    }
                    int sz = m.getInsnsSize();
                    if (sz > bestPostSize) {
                        bestPostSize = sz;
                        bestPost = m.name;
                    }
                }
            }
            if (bestPost != null) {
                ctx.addMethod("NotificationCenter", "postNotificationName", bestPost);
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "messagesDeleted")) {
                ctx.addField("NotificationCenter", "messagesDeleted", "messagesDeleted");
            } else {
                String mcDesc = ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER) != null
                        ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER))
                        : null;
                String delMeth = ctx.methodMap.get("MessagesController#deleteMessages");
                if (mcDesc != null && delMeth != null) {
                    String lastNotifInt = null;
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(mcDesc, delMeth, null, notifCenterDesc)) {
                        if ("I".equals(rf.typeDesc)) {
                            lastNotifInt = rf.name;
                        }
                    }
                    if (lastNotifInt != null) {
                        ctx.addField("NotificationCenter", "messagesDeleted", lastNotifInt);
                    }
                }
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "tlSchemeParseException")) {
                ctx.addField("NotificationCenter", "tlSchemeParseException", "tlSchemeParseException");
            } else {
                String tlErrField = scanner.findReadStaticFieldBeforeString(
                        DexScanner.javaToDesc(ClassNames.LAUNCH_ACTIVITY),
                        "didReceivedNotification",
                        new String[]{"I", "I", "[Ljava/lang/Object;"},
                        notifCenterDesc, "I", "TL Error");
                if (tlErrField != null) {
                    ctx.addField("NotificationCenter", "tlSchemeParseException", tlErrField);
                }
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "dialogsNeedReload")) {
                ctx.addField("NotificationCenter", "dialogsNeedReload", "dialogsNeedReload");
            } else {
                String mcDesc = ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER) != null
                        ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER))
                        : null;
                String pinDialogMeth = ctx.methodMap.get("MessagesController#pinDialog");
                if (mcDesc != null && pinDialogMeth != null) {
                    String[] pinParams = new String[]{
                            "J", "Z", ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer"), "J"
                    };
                    List<DexScanner.FieldInfo> pinReads = scanner.getReadStaticFieldsInMethod(
                            mcDesc, pinDialogMeth, pinParams, notifCenterDesc);
                    if (pinReads.isEmpty()) {
                        pinReads = scanner.getReadStaticFieldsInMethod(
                                mcDesc, pinDialogMeth, null, notifCenterDesc);
                    }
                    for (DexScanner.FieldInfo sf : pinReads) {
                        if ("I".equals(sf.typeDesc)) {
                            ctx.addField("NotificationCenter", "dialogsNeedReload", sf.name);
                            break;
                        }
                    }
                }
            }
        }

        String androidUtilsDesc = CoreMediaMappingResolver.findAndroidUtilities(scanner);
        if (androidUtilsDesc != null) {
            ctx.addClass(ClassNames.ANDROID_UTILITIES, androidUtilsDesc);
            String addToClipboard = scanner.findMethodByString(
                    androidUtilsDesc, "clipboard", true, "Z", "Ljava/lang/CharSequence;");
            if (addToClipboard != null) {
                ctx.addMethod("AndroidUtilities", "addToClipboard", addToClipboard);
            }
            CoreMediaMappingResolver.resolveAndroidUtilitiesFontTargets(ctx, scanner, androidUtilsDesc);
        }

        String abMenuClickDesc = UiMappingResolver.findActionBarMenuOnItemClick(scanner, actionBarDesc);
        String abMenuClickFieldHint = null;
        String abMenuClickMethodHint = null;
        if (abMenuClickDesc == null && actionBarDesc != null) {
            String[] traced = UiMappingResolver.findActionBarMenuOnItemClickViaMenu(scanner, actionBarDesc);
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
                String setCb = MappingContext.hasMethodNamed(scanner, actionBarDesc, "setActionBarMenuOnItemClick")
                        ? "setActionBarMenuOnItemClick"
                        : scanner.findSingleMethod(actionBarDesc, false, "V", abMenuClickDesc);
                if (setCb != null) {
                    ctx.addMethod("ActionBar", "setActionBarMenuOnItemClick", setCb);
                }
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

        String fileLoadOpDesc = CoreMediaMappingResolver.findFileLoadOperation(scanner);
        if (fileLoadOpDesc != null) {
            ctx.addClass(ClassNames.FILE_LOAD_OPERATION, fileLoadOpDesc);
            for (DexScanner.MethodInfo m : scanner.getMethods(fileLoadOpDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0 && m.getInsnsSize() > 15 && m.getInsnsSize() < 200) {
                    List<DexScanner.FieldInfo> writes = scanner.getWrittenFieldsInMethod(fileLoadOpDesc, m.name, new String[0], fileLoadOpDesc);
                    int intWrites = 0;
                    for (DexScanner.FieldInfo wf : writes) {
                        if ("I".equals(wf.typeDesc) || "B".equals(wf.typeDesc) || "S".equals(wf.typeDesc)) intWrites++;
                    }
                    if (intWrites >= 4) {
                        ctx.addMethod("FileLoadOperation", "updateParams", m.name);
                        List<String> uniqInts = new ArrayList<>();
                        for (DexScanner.FieldInfo wf : writes) {
                            if (("I".equals(wf.typeDesc) || "B".equals(wf.typeDesc) || "S".equals(wf.typeDesc))
                                    && !uniqInts.contains(wf.name)) {
                                uniqInts.add(wf.name);
                            }
                        }
                        if (uniqInts.size() >= 4) {
                            ctx.addField("FileLoadOperation", "downloadChunkSizeBig", uniqInts.get(0));
                            ctx.addField("FileLoadOperation", "maxDownloadRequests", uniqInts.get(1));
                            ctx.addField("FileLoadOperation", "maxDownloadRequestsBig", uniqInts.get(2));
                            ctx.addField("FileLoadOperation", "maxCdnParts", uniqInts.get(3));
                        }
                        break;
                    }
                }
            }
        }

        CoreMediaMappingResolver.resolveFileUploadOperation(ctx, scanner);

        String chatMsgCellDesc = UiMappingResolver.findChatMessageCell(scanner, msgObjDesc);
        if (chatMsgCellDesc != null) {
            ctx.addClass(ClassNames.CHAT_MESSAGE_CELL, chatMsgCellDesc);
            if (msgObjDesc != null) {
                DexScanner.MethodInfo measureTimeMeth = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && msgObjDesc.equals(m.paramDescs[0]) && m.readsFieldNamed("date")) {
                        if ("measureTime".equals(m.name)) {
                            measureTimeMeth = m;
                            break;
                        }
                        if (m.getInsnsSize() > 200
                                && (measureTimeMeth == null || m.getInsnsSize() < measureTimeMeth.getInsnsSize())) {
                            measureTimeMeth = m;
                        }
                    }
                }
                if (measureTimeMeth == null) {
                    // Fallback when TLRPC$Message#date is obfuscated (e.g. Nekogram)
                    for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                                && msgObjDesc.equals(m.paramDescs[0])
                                && m.getInsnsSize() > 200 && m.getInsnsSize() < 3500) {
                            boolean writesCs = false;
                            int intWrites = 0;
                            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(chatMsgCellDesc, m.name, m.paramDescs, chatMsgCellDesc)) {
                                if ("Ljava/lang/CharSequence;".equals(wf.typeDesc)
                                        || "Landroid/text/SpannableStringBuilder;".equals(wf.typeDesc)) {
                                    writesCs = true;
                                } else if ("I".equals(wf.typeDesc)) intWrites++;
                            }
                            if (writesCs && intWrites >= 2) {
                                if (measureTimeMeth == null || m.getInsnsSize() > measureTimeMeth.getInsnsSize()) {
                                    measureTimeMeth = m;
                                }
                            }
                        }
                    }
                }
                if (measureTimeMeth != null) {
                    ctx.addMethod("ChatMessageCell", "measureTime", measureTimeMeth.name);

                    if (themeDesc != null) {
                        Map<String, Integer> paintReads = new HashMap<>();
                        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(chatMsgCellDesc, measureTimeMeth.name, new String[]{msgObjDesc}, themeDesc)) {
                            if ("Landroid/text/TextPaint;".equals(rf.typeDesc)) {
                                Integer c = paintReads.get(rf.name);
                                paintReads.put(rf.name, c == null ? 1 : c + 1);
                            }
                        }
                        String bestTimePaint = null;
                        int bestPaintCount = 0;
                        for (Map.Entry<String, Integer> pe : paintReads.entrySet()) {
                            if (pe.getValue() > bestPaintCount) {
                                bestPaintCount = pe.getValue();
                                bestTimePaint = pe.getKey();
                            }
                        }
                        if (bestTimePaint != null) {
                            ctx.addField("Theme", "chat_timePaint", bestTimePaint);
                        }
                    }

                    String timeStrField = null;
                    List<String> intWriteSeq = new ArrayList<>();
                    Map<String, Integer> intWriteCounts = new HashMap<>();
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(chatMsgCellDesc, measureTimeMeth.name, new String[]{msgObjDesc}, chatMsgCellDesc)) {
                        if (("Ljava/lang/CharSequence;".equals(wf.typeDesc)
                                || "Landroid/text/SpannableStringBuilder;".equals(wf.typeDesc)) && timeStrField == null) {
                            timeStrField = wf.name;
                        } else if ("I".equals(wf.typeDesc)) {
                            Integer c = intWriteCounts.get(wf.name);
                            intWriteCounts.put(wf.name, c == null ? 1 : c + 1);
                            intWriteSeq.add(wf.name);
                        }
                    }
                    if (timeStrField == null) {
                        for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
                            if (!f.isStatic && "currentTimeString".equals(f.name)) {
                                timeStrField = f.name;
                                break;
                            }
                        }
                    }
                    if (timeStrField != null) {
                        ctx.addField("ChatMessageCell", "currentTimeString", timeStrField);
                    }
                    String resolvedTimeWidth = null;
                    int bestTimeWidthWrites = 0;
                    for (String name : intWriteSeq) {
                        int cnt = intWriteCounts.get(name);
                        if (cnt > bestTimeWidthWrites) {
                            bestTimeWidthWrites = cnt;
                            resolvedTimeWidth = name;
                        }
                    }
                    String resolvedTimeTextWidth = null;
                    if (resolvedTimeWidth != null) {
                        int firstIdx = intWriteSeq.indexOf(resolvedTimeWidth);
                        String nextCand = (firstIdx + 1 < intWriteSeq.size() && !resolvedTimeWidth.equals(intWriteSeq.get(firstIdx + 1)))
                                ? intWriteSeq.get(firstIdx + 1) : null;
                        String prevCand = (firstIdx - 1 >= 0 && !resolvedTimeWidth.equals(intWriteSeq.get(firstIdx - 1)))
                                ? intWriteSeq.get(firstIdx - 1) : null;
                        if (nextCand != null && prevCand != null) {
                            int nextCnt = intWriteCounts.get(nextCand);
                            int prevCnt = intWriteCounts.get(prevCand);
                            resolvedTimeTextWidth = (prevCnt >= 2 && nextCnt < 2) ? prevCand : nextCand;
                        } else if (nextCand != null) {
                            resolvedTimeTextWidth = nextCand;
                        } else if (prevCand != null) {
                            resolvedTimeTextWidth = prevCand;
                        }
                    }
                    if (resolvedTimeTextWidth != null) {
                        ctx.addField("ChatMessageCell", "timeTextWidth", resolvedTimeTextWidth);
                    }
                    if (resolvedTimeWidth != null) {
                        ctx.addField("ChatMessageCell", "timeWidth", resolvedTimeWidth);
                    }
                }
            }
            if (msgObjDesc != null) {
                DexScanner.MethodInfo getMsgObjM = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(chatMsgCellDesc)) {
                    if (!m.isStatic && m.paramDescs.length == 0 && msgObjDesc.equals(m.returnDesc)) {
                        if (getMsgObjM == null || m.getInsnsSize() < getMsgObjM.getInsnsSize()) {
                            getMsgObjM = m;
                        }
                    }
                }
                if (getMsgObjM != null) {
                    ctx.addMethod("ChatMessageCell", "getMessageObject", getMsgObjM.name);
                }
                CoreChatCellMappingResolver.resolveChatMessageCellGroup(ctx, scanner, chatMsgCellDesc, msgObjDesc);
            }
            CoreChatCellMappingResolver.resolveChatMessageCellMediaOverlays(ctx, scanner, chatMsgCellDesc, msgObjDesc);
            CoreChatCellMappingResolver.resolveChatMessageCellForwardHeader(ctx, scanner, chatMsgCellDesc, msgObjDesc);
            // Find ChatActivity$ChatMessageCellDelegate implementation on ChatActivity (largest didPressImage)
            boolean resolvedDelegateImpl = false;
            for (int pass = 0; pass < 2 && !resolvedDelegateImpl; pass++) {
                if (chatActDesc != null) {
                    for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
                        if (f.isStatic || f.typeDesc.startsWith("[") || f.typeDesc.length() <= 2) continue;
                        boolean pkgOk = pass == 0
                                ? (f.typeDesc.startsWith("Lorg/telegram/ui/")
                                   && !f.typeDesc.startsWith("Lorg/telegram/ui/Cells/")
                                   && !f.typeDesc.startsWith("Lorg/telegram/ui/Components/")
                                   && !f.typeDesc.startsWith("Lorg/telegram/ui/ActionBar/"))
                                : (!f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/"));
                        if (!pkgOk) continue;
                        for (DexScanner.MethodInfo m : scanner.getMethods(f.typeDesc)) {
                            if (!m.isStatic && "V".equals(m.returnDesc) && m.getInsnsSize() > 500
                                    && ((m.paramDescs.length == 4
                                            && chatMsgCellDesc.equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                                            && "F".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]))
                                        || (m.paramDescs.length == 3
                                            && chatMsgCellDesc.equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                                            && "F".equals(m.paramDescs[2])))) {
                                ctx.addClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE, f.typeDesc);
                                ctx.addMethod("ChatActivity$ChatMessageCellDelegate", "didPressImage", m.name);
                                resolvedDelegateImpl = true;
                                break;
                            }
                        }
                        if (resolvedDelegateImpl) break;
                    }
                }
            }
            if (!resolvedDelegateImpl) {
                for (int pass = 0; pass < 2 && !resolvedDelegateImpl; pass++) {
                    for (DexScanner.FieldInfo f : scanner.getFields(chatMsgCellDesc)) {
                        if (f.isStatic || f.typeDesc.startsWith("[") || f.typeDesc.length() <= 2) continue;
                        boolean pkgOk = pass == 0
                                ? (f.typeDesc.startsWith("Lorg/telegram/ui/")
                                   && !f.typeDesc.startsWith("Lorg/telegram/ui/Cells/")
                                   && !f.typeDesc.startsWith("Lorg/telegram/ui/Components/")
                                   && !f.typeDesc.startsWith("Lorg/telegram/ui/ActionBar/"))
                                : (!f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/"));
                        if (!pkgOk) continue;
                        for (DexScanner.MethodInfo m : scanner.getMethods(f.typeDesc)) {
                            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                                    && chatMsgCellDesc.equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1])
                                    && "F".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])) {
                                ctx.addClass(ClassNames.CHAT_MESSAGE_CELL_DELEGATE, f.typeDesc);
                                ctx.addMethod("ChatActivity$ChatMessageCellDelegate", "didPressImage", m.name);
                                resolvedDelegateImpl = true;
                                break;
                            }
                        }
                        if (resolvedDelegateImpl) break;
                    }
                }
            }
            CoreLiquidGlassMappingResolver.resolveChatMessageCellBgDrawMethods(ctx, scanner, chatMsgCellDesc);
        }

        // 6. SettingsActivity, SettingCell$Factory, UItem, and legacy DrawerLayoutAdapter
        UiMappingResolver.resolveSettingsClasses(ctx, scanner);
        UiMappingResolver.resolveDrawerClasses(ctx, scanner, launchActDesc);

        // 7. AlertDialog$Builder & OnButtonClickListener
        UiMappingResolver.resolveAlertDialog(ctx, scanner);

        // 8. SQLite classes
        TgnetMappingResolver.resolveSQLite(ctx, scanner);

        // 9. Obfuscated tgnet chat flags & sponsored messages hook
        if (tgnetObfuscated) {
            TgnetMappingResolver.resolveObfuscatedChatFlags(ctx, scanner);
        }
        TgnetMappingResolver.resolveSponsoredMessagesMethod(ctx, scanner, msgCtrlDesc, sponsoredReqDescHint);

        // 10. RecyclerView / LinearLayoutManager, HidePhone targets & R8-obfuscated client native settings
        UiMappingResolver.resolveRecyclerView(ctx, scanner);
        UiMappingResolver.resolveHidePhoneTargets(ctx, scanner);
        UiMappingResolver.resolveSpoilerTargets(ctx, scanner);
        UiMappingResolver.resolveAutoSplitTargets(ctx, scanner, msgCtrlDesc);
        CorePrivacyAndStorageMappingResolver.resolvePrivacyAndUxExtras(
                ctx,
                scanner,
                baseControllerDesc,
                sharedConfigDesc,
                ctx.resolvedDescOrRaw(ClassNames.NOTIFICATIONS_CONTROLLER),
                ctx.resolvedDescOrRaw(ClassNames.MEDIA_CONTROLLER),
                msgObjDesc,
                ctx.resolvedDescOrRaw(ClassNames.PHOTO_VIEWER),
                ctx.resolvedDescOrRaw(ClassNames.CHAT_MESSAGE_CELL));
        ClientNativeSettingsResolver.resolveClientNativeSettings(ctx, scanner, baseFragmentDesc);

    }

    static String extractVideoInfoLayoutFromOnLayoutWrites(List<String> slWrites) {
        return CoreChatCellMappingResolver.extractVideoInfoLayoutFromOnLayoutWrites(slWrites);
    }

    private static void resolveContactsController(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        String rawDesc = DexScanner.javaToDesc(ClassNames.CONTACTS_CONTROLLER);
        if (MappingContext.hasClass(scanner, rawDesc)
                && MappingContext.hasFieldNamed(scanner, rawDesc, "contactsDict")
                && MappingContext.hasMethodNamed(scanner, rawDesc, "getInstance")) {
            ctx.addClass(ClassNames.CONTACTS_CONTROLLER, rawDesc);
            ctx.addMethod("ContactsController", "getInstance", "getInstance");
            ctx.addField("ContactsController", "contactsDict", "contactsDict");
            return;
        }
        String baseCtrlDesc = msgCtrlDesc != null ? scanner.getSuperClass(msgCtrlDesc) : null;
        if ("Ljava/lang/Object;".equals(baseCtrlDesc)) baseCtrlDesc = null;
        final String[] found = new String[3];
        final int[] hits = new int[1];
        scanner.findClassByPredicate(null, baseCtrlDesc, (desc, fields, methods) -> {
            if (desc.equals(msgCtrlDesc)) return false;
            int hmCount = 0;
            int chmCount = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic) continue;
                if ("Ljava/util/HashMap;".equals(f.typeDesc)) hmCount++;
                else if (f.typeDesc.endsWith("/ConcurrentHashMap;")) chmCount++;
            }
            if (hmCount < 4 || chmCount < 1) return false;

            String instM = null;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic && m.paramDescs.length == 1
                        && "I".equals(m.paramDescs[0]) && desc.equals(m.returnDesc)) {
                    instM = m.name;
                    break;
                }
            }
            if (instM == null) return false;

            String dictF = null;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "J".equals(m.paramDescs[0]) && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 35) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, desc)) {
                        if (rf.typeDesc.endsWith("/ConcurrentHashMap;")) {
                            dictF = rf.name;
                            break;
                        }
                    }
                    if (dictF != null) break;
                }
            }
            if (dictF != null) {
                hits[0]++;
                found[0] = desc;
                found[1] = instM;
                found[2] = dictF;
            }
            return false;
        });
        if (hits[0] == 1 && found[0] != null) {
            ctx.addClass(ClassNames.CONTACTS_CONTROLLER, found[0]);
            ctx.addMethod("ContactsController", "getInstance", found[1]);
            ctx.addField("ContactsController", "contactsDict", found[2]);
        }
    }
}
