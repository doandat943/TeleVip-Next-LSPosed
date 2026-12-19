package com.magiii.televipnext.telegram.obfuscate.auto.ui;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves {@code MainTabsActivity} tabs, UI visibility methods, and NewsFeed gate mappings.
 */
public final class UiMainTabsResolver {

    private UiMainTabsResolver() {}

    public static void resolveMainTabs(MappingContext ctx, DexScanner scanner, String userConfigDesc) {
        if (userConfigDesc != null) {
            String showCallsTabField = null;
            if (MappingContext.hasFieldNamed(scanner, userConfigDesc, "showCallsTab")) {
                showCallsTabField = "showCallsTab";
            }
            if (showCallsTabField == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                    if (m.codeOff == 0 || !m.usesString("showCallsTab")) continue;
                    DexScanner.FieldInfo fi = scanner.findInstanceFieldWrittenAfterString(
                            userConfigDesc, m.name, m.paramDescs, "showCallsTab", userConfigDesc, "Z", 12);
                    if (fi != null) {
                        showCallsTabField = fi.name;
                        break;
                    }
                }
            }
            if (showCallsTabField != null) {
                ctx.addField("UserConfig", "showCallsTab", showCallsTabField);
            }
        }

        String mainTabsDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/", null, "askAboutContacts2", "my_profile");
        if ((mainTabsDesc == null || "Lorg/telegram/ui/ContactsActivity;".equals(mainTabsDesc))
                && !scanner.getMethods("Lorg/telegram/ui/MainTabsActivity;").isEmpty()) {
            mainTabsDesc = "Lorg/telegram/ui/MainTabsActivity;";
        }
        if (mainTabsDesc == null || "Lorg/telegram/ui/ContactsActivity;".equals(mainTabsDesc)) {
            // Classic-UI forks (e.g. Nullgram) still ship ViewPagerFixed without MainTabsActivity
            resolveStandaloneViewPagerFixed(ctx, scanner);
            return;
        }
        ctx.addClass(ClassNames.MAIN_TABS_ACTIVITY, mainTabsDesc);

        String tabsArrField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "tabs") ? "tabs" : null;
        String wrapperField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "tabsViewWrapper") ? "tabsViewWrapper" : null;
        String fadeViewField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "fadeView") ? "fadeView" : null;
        String tabsViewField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "tabsView") ? "tabsView" : null;
        String animLinearDesc = null;
        String setViewVisibleMethod = null;
        int frameLayoutFieldCount = 0;
        String uniqueFrameLayoutField = null;

        for (DexScanner.FieldInfo f : scanner.getFields(mainTabsDesc)) {
            if (f.isStatic) continue;
            if (tabsArrField == null && f.typeDesc.startsWith("[L") && !f.typeDesc.startsWith("[Ljava/")) {
                tabsArrField = f.name;
            }
            if ("Landroid/widget/FrameLayout;".equals(f.typeDesc)) {
                frameLayoutFieldCount++;
                uniqueFrameLayoutField = f.name;
            }
            if (setViewVisibleMethod == null && f.typeDesc.startsWith("L")
                    && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/") && !f.typeDesc.startsWith("[")) {
                String sup = scanner.getSuperClass(f.typeDesc);
                if (sup != null && !"Ljava/lang/Object;".equals(sup)) {
                    String candidateVisible = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(sup)) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                                && "Landroid/view/View;".equals(m.paramDescs[0])
                                && "Z".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2])) {
                            if ("setViewVisible".equals(m.name)) {
                                candidateVisible = m.name;
                                break;
                            }
                            if (candidateVisible == null) {
                                candidateVisible = m.name;
                            }
                        }
                    }
                    if (candidateVisible != null) {
                        if (tabsViewField == null) tabsViewField = f.name;
                        animLinearDesc = sup;
                        setViewVisibleMethod = candidateVisible;
                    }
                }
            }
        }

        if (tabsArrField != null) ctx.addField("MainTabsActivity", "tabs", tabsArrField);
        if (tabsViewField != null) ctx.addField("MainTabsActivity", "tabsView", tabsViewField);
        if (setViewVisibleMethod != null) ctx.addMethod("AnimatedLinearLayout", "setViewVisible", setViewVisibleMethod);

        String checkCallTabMethod = null;
        String[] checkCallTabParams = null;
        if (MappingContext.hasMethodNamed(scanner, mainTabsDesc, "checkUi_callTabVisible")) {
            for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && "checkUi_callTabVisible".equals(m.name)) {
                    checkCallTabMethod = m.name;
                    checkCallTabParams = m.paramDescs;
                    break;
                }
            }
        }
        String selectTabMethod = null;
        String tabsPosMethod = MappingContext.hasZeroArgMethodNamed(scanner, mainTabsDesc, "checkUi_tabsPosition")
                ? "checkUi_tabsPosition" : null;
        String fadeViewMethod = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (checkCallTabMethod == null && m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                    && !"prepareFragmentToSlide".equals(m.name) && setViewVisibleMethod != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, null)) {
                    if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                            && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                        checkCallTabMethod = m.name;
                        checkCallTabParams = m.paramDescs;
                        break;
                    }
                }
            } else if (selectTabMethod == null && m.paramDescs.length == 2
                    && "I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                selectTabMethod = m.name;
            } else if (tabsPosMethod == null && m.paramDescs.length == 4
                    && "I".equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1]) && "F".equals(m.paramDescs[2])) {
                List<String> selfVoidCalls = new ArrayList<>();
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, mainTabsDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                        selfVoidCalls.add(ref.name);
                    }
                }
                if (selfVoidCalls.size() >= 2) {
                    tabsPosMethod = selfVoidCalls.get(0);
                    fadeViewMethod = selfVoidCalls.get(1);
                } else if (selfVoidCalls.size() == 1) {
                    tabsPosMethod = selfVoidCalls.get(0);
                }
            }
        }

        // Resolve tabsViewWrapper via checkUi_tabsPosition (never pick searchTabButton alphabetically!)
        if (wrapperField == null && tabsPosMethod != null) {
            Map<String, Integer> flReads = new HashMap<>();
            String firstFl = null;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    mainTabsDesc, tabsPosMethod, new String[0], mainTabsDesc)) {
                if ("Landroid/widget/FrameLayout;".equals(rf.typeDesc)
                        || (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")
                            && !rf.name.equals(tabsViewField)
                            && scanner.isSubclassOf(rf.typeDesc, "Landroid/widget/FrameLayout;"))) {
                    if (firstFl == null) firstFl = rf.name;
                    flReads.put(rf.name, flReads.getOrDefault(rf.name, 0) + 1);
                }
            }
            int bestFlCnt = 0;
            for (Map.Entry<String, Integer> e : flReads.entrySet()) {
                if (e.getValue() > bestFlCnt) {
                    bestFlCnt = e.getValue();
                    wrapperField = e.getKey();
                }
            }
            if (wrapperField == null) wrapperField = firstFl;
        }
        if (wrapperField == null && frameLayoutFieldCount == 1) {
            wrapperField = uniqueFrameLayoutField;
        }
        if (wrapperField != null) ctx.addField("MainTabsActivity", "tabsViewWrapper", wrapperField);

        if (fadeViewField == null && fadeViewMethod != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    mainTabsDesc, fadeViewMethod, new String[0], mainTabsDesc)) {
                if ("Landroid/view/View;".equals(rf.typeDesc)
                        || (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")
                        && "Landroid/view/View;".equals(scanner.getSuperClass(rf.typeDesc)))) {
                    fadeViewField = rf.name;
                    break;
                }
            }
        }
        if (checkCallTabMethod == null && setViewVisibleMethod != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Z".equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, null)) {
                    if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                            && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                        checkCallTabMethod = m.name;
                        checkCallTabParams = m.paramDescs;
                        break;
                    }
                }
                if (checkCallTabMethod != null) break;
            }
        }
        if (checkCallTabMethod == null && setViewVisibleMethod != null) {
            String mappedOnResume = ctx.methodMap.get("MainTabsActivity#onResume");
            for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                if ("<init>".equals(m.name) || "<clinit>".equals(m.name)
                        || "onResume".equals(m.name)
                        || "rebuildTabs".equals(m.name)
                        || (mappedOnResume != null && mappedOnResume.equals(m.name))
                        || (tabsPosMethod != null && tabsPosMethod.equals(m.name))
                        || (fadeViewMethod != null && fadeViewMethod.equals(m.name))) {
                    continue;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, null)) {
                    if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                            && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                        checkCallTabMethod = m.name;
                        checkCallTabParams = m.paramDescs;
                        break;
                    }
                }
                if (checkCallTabMethod != null) break;
            }
        }
        if (checkCallTabMethod != null && checkCallTabParams != null && setViewVisibleMethod != null) {
            int setVisCalls = 0;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, checkCallTabMethod, checkCallTabParams, null)) {
                if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                        && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                    setVisCalls++;
                }
            }
            if (setVisCalls >= 4) {
                List<String> uniqZFields = new ArrayList<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        mainTabsDesc, checkCallTabMethod, checkCallTabParams, mainTabsDesc)) {
                    if ("Z".equals(rf.typeDesc) && !uniqZFields.contains(rf.name)) {
                        uniqZFields.add(rf.name);
                    }
                }
                if (uniqZFields.size() >= 2) {
                    ctx.addField("MainTabsActivity", "showFeedTab", uniqZFields.get(0));
                    ctx.addField("MainTabsActivity", "showCallsTab", uniqZFields.get(1));
                }
            }
        }
        if (fadeViewField == null) {
            // Only fall back to a unique raw android.view.View field (never mis-map HintView2/accountSwitchHint!)
            fadeViewField = scanner.findSingleField(mainTabsDesc, false, "Landroid/view/View;");
        }

        if (fadeViewField != null) ctx.addField("MainTabsActivity", "fadeView", fadeViewField);
        if (checkCallTabMethod != null) ctx.addMethod("MainTabsActivity", "checkUi_callTabVisible", checkCallTabMethod);
        if (selectTabMethod != null) {
            ctx.addMethod("MainTabsActivity", "selectTab", selectTabMethod);
            String indexToPosMethod = resolveMainTabsIndexToPosition(scanner, mainTabsDesc, selectTabMethod);
            if (indexToPosMethod != null) {
                ctx.addMethod("MainTabsActivity", "indexToPosition", indexToPosMethod);
            }
        }
        if (tabsPosMethod != null) ctx.addMethod("MainTabsActivity", "checkUi_tabsPosition", tabsPosMethod);
        if (fadeViewMethod != null) ctx.addMethod("MainTabsActivity", "checkUi_fadeView", fadeViewMethod);

        resolveNewsFeedGates(ctx, scanner, mainTabsDesc);
        if (setViewVisibleMethod != null && checkCallTabMethod != null) {
            String mappedOptTabs = ctx.methodMap.get("MainTabsActivity#checkOptionalTabs");
            String mappedOnResume = ctx.methodMap.get("MainTabsActivity#onResume");
            String exactContactsFeed = null;
            String oneBoolCand = null;
            String zeroArgCand = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.name.equals(checkCallTabMethod)) continue;
                if ("<init>".equals(m.name) || "<clinit>".equals(m.name)
                        || "onResume".equals(m.name)
                        || "prepareFragmentToSlide".equals(m.name)
                        || "rebuildTabs".equals(m.name)
                        || (mappedOnResume != null && mappedOnResume.equals(m.name))
                        || (mappedOptTabs != null && mappedOptTabs.equals(m.name))
                        || (tabsPosMethod != null && tabsPosMethod.equals(m.name))
                        || (fadeViewMethod != null && fadeViewMethod.equals(m.name))) {
                    continue;
                }
                boolean isZero = m.paramDescs.length == 0;
                boolean isOneBool = m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]);
                if (!isZero && !isOneBool) continue;

                boolean callsSetVis = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, null)) {
                    if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                            && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                        callsSetVis = true;
                        break;
                    }
                }
                if (!callsSetVis) continue;
                if ("checkUi_contactsOrFeedTabVisible".equals(m.name) || "checkUi_contactTabVisible".equals(m.name)) {
                    exactContactsFeed = m.name;
                    break;
                } else if (isOneBool && oneBoolCand == null) {
                    oneBoolCand = m.name;
                } else if (isZero && zeroArgCand == null) {
                    zeroArgCand = m.name;
                }
            }
            String chosenContactsFeed = exactContactsFeed != null ? exactContactsFeed
                    : (oneBoolCand != null ? oneBoolCand : zeroArgCand);
            if (chosenContactsFeed != null) {
                ctx.addMethod("MainTabsActivity", "checkUi_contactsOrFeedTabVisible", chosenContactsFeed);
            }
        }

        String vpaDesc = scanner.getSuperClass(mainTabsDesc);
        if (vpaDesc != null && !"Ljava/lang/Object;".equals(vpaDesc)) {
            String vpFieldName = null;
            String vpLayoutDesc = null;
            String vpFixedDesc = null;
            for (DexScanner.FieldInfo f : scanner.getFields(vpaDesc)) {
                if (f.isStatic) continue;
                String sup = scanner.getSuperClass(f.typeDesc);
                if (sup != null && !sup.startsWith("Landroid/") && !sup.startsWith("Ljava/")) {
                    vpFieldName = f.name;
                    vpLayoutDesc = f.typeDesc;
                    vpFixedDesc = sup;
                    break;
                }
            }
            if (vpFieldName != null && vpLayoutDesc != null) {
                ctx.addField("ViewPagerActivity", "viewPager", vpFieldName);
                ctx.addClass(ClassNames.VIEW_PAGER_ACTIVITY_PAGER_LAYOUT, vpLayoutDesc);

                String backwardMeth = null;
                String forwardMeth = null;
                boolean exactBackward = false;
                boolean exactForward = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(vpLayoutDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Landroid/view/MotionEvent;".equals(m.paramDescs[0])) {
                        if ("onTouchEvent".equals(m.name)
                                || "onInterceptTouchEvent".equals(m.name)
                                || "dispatchTouchEvent".equals(m.name)
                                || "onHoverEvent".equals(m.name)
                                || "onGenericMotionEvent".equals(m.name)
                                || "onTrackballEvent".equals(m.name)) {
                            continue;
                        }
                        if ("canScrollBackward".equals(m.name)) {
                            backwardMeth = m.name;
                            exactBackward = true;
                        } else if ("canScrollForward".equals(m.name)) {
                            forwardMeth = m.name;
                            exactForward = true;
                        } else if (m.containsConstInt(1) || delegatesToMainTabsWithConstInt1(scanner, vpLayoutDesc, vpaDesc, mainTabsDesc, m)) {
                            if (!exactForward && forwardMeth == null) {
                                forwardMeth = m.name;
                            }
                        } else {
                            if (!exactBackward && backwardMeth == null) {
                                backwardMeth = m.name;
                            }
                        }
                    }
                }
                if (backwardMeth != null) ctx.addMethod("ViewPagerActivityPagerLayout", "canScrollBackward", backwardMeth);
                if (forwardMeth != null) ctx.addMethod("ViewPagerActivityPagerLayout", "canScrollForward", forwardMeth);

                String getPosMeth = null;
                String scrollToPosMeth = null;
                String onBackName = ctx.methodMap.getOrDefault("BaseFragment#onBackPressed", "onBackPressed");
                String[] onBackSigs = "onBackPressed".equals(onBackName)
                        ? new String[]{onBackName}
                        : new String[]{onBackName, "onBackPressed"};
                for (String backCandidate : onBackSigs) {
                    if (backCandidate == null || backCandidate.isEmpty()) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            mainTabsDesc, backCandidate, new String[]{"Z"}, null)) {
                        if (!ref.ownerDesc.equals(vpFixedDesc) && !ref.ownerDesc.equals(vpLayoutDesc)) continue;
                        if (getPosMeth == null && ref.paramDescs.length == 0 && "I".equals(ref.returnDesc)) {
                            getPosMeth = ref.name;
                        } else if (scrollToPosMeth == null
                                && ((ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0]))
                                        || (ref.paramDescs.length == 2 && "I".equals(ref.paramDescs[0])
                                                && "Ljava/lang/Boolean;".equals(ref.paramDescs[1])))
                                && ("Z".equals(ref.returnDesc) || "V".equals(ref.returnDesc))) {
                            scrollToPosMeth = ref.name;
                        }
                    }
                    if (getPosMeth != null && scrollToPosMeth != null) break;
                }
                if (vpFixedDesc != null) {
                    if (getPosMeth == null && MappingContext.hasZeroArgMethodNamed(scanner, vpFixedDesc, "getCurrentPosition")) {
                        getPosMeth = "getCurrentPosition";
                    }
                    if (scrollToPosMeth == null) {
                        for (DexScanner.MethodInfo m : scanner.getMethods(vpFixedDesc)) {
                            if (!m.isStatic && "scrollToPosition".equals(m.name)
                                    && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                                scrollToPosMeth = "scrollToPosition";
                                break;
                            }
                        }
                    }
                }
                if (getPosMeth != null) ctx.addMethod("ViewPagerFixed", "getCurrentPosition", getPosMeth);
                if (scrollToPosMeth != null) ctx.addMethod("ViewPagerFixed", "scrollToPosition", scrollToPosMeth);
            }
        }
    }

    private static boolean delegatesToMainTabsWithConstInt1(
            DexScanner scanner,
            String vpLayoutDesc,
            String vpaDesc,
            String mainTabsDesc,
            DexScanner.MethodInfo m) {
        if (m.codeOff == 0) return false;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(vpLayoutDesc, m.name, m.paramDescs, vpaDesc)) {
            if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 1
                    && "Landroid/view/MotionEvent;".equals(ref.paramDescs[0])) {
                for (DexScanner.MethodInfo tm : scanner.getMethods(mainTabsDesc)) {
                    if (!tm.isStatic && ref.name.equals(tm.name) && "Z".equals(tm.returnDesc)
                            && tm.paramDescs.length == 1
                            && "Landroid/view/MotionEvent;".equals(tm.paramDescs[0])
                            && tm.containsConstInt(1)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void resolveStandaloneViewPagerFixed(MappingContext ctx, DexScanner scanner) {
        String vpFixedDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/ViewPagerFixed;")
                ? "Lorg/telegram/ui/Components/ViewPagerFixed;" : null;
        if (vpFixedDesc == null) {
            vpFixedDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
                if (fields.size() < 20 || methods.size() < 40) return false;
                boolean hasVel = false;
                boolean hasViewArr = false;
                for (DexScanner.FieldInfo f : fields) {
                    if (f.isStatic) continue;
                    if ("Landroid/view/VelocityTracker;".equals(f.typeDesc)) hasVel = true;
                    else if ("[Landroid/view/View;".equals(f.typeDesc)) hasViewArr = true;
                }
                return hasVel && hasViewArr;
            });
        }
        if (vpFixedDesc == null) return;
        if (MappingContext.hasZeroArgMethodNamed(scanner, vpFixedDesc, "getCurrentPosition")) {
            ctx.addMethod("ViewPagerFixed", "getCurrentPosition", "getCurrentPosition");
        }
        String scrollM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(vpFixedDesc)) {
            if (m.isStatic || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])) continue;
            if ("scrollToPosition".equals(m.name)) {
                scrollM = "scrollToPosition";
                break;
            }
            if ("Z".equals(m.returnDesc) && m.getInsnsSize() >= 80 && scrollM == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(vpFixedDesc, m.name, m.paramDescs, vpFixedDesc)) {
                    if ("Landroid/animation/ValueAnimator;".equals(rf.typeDesc) || "currentPosition".equals(rf.name)) {
                        scrollM = m.name;
                        break;
                    }
                }
            }
        }
        if (scrollM != null) {
            ctx.addMethod("ViewPagerFixed", "scrollToPosition", scrollM);
        }
    }

    private static boolean isAnimatedLinearOwner(DexScanner scanner, String ownerDesc, String animLinearDesc) {
        if (ownerDesc == null) return false;
        return ownerDesc.equals(animLinearDesc)
                || "Lorg/telegram/ui/Components/AnimatedLinearLayout;".equals(ownerDesc)
                || (animLinearDesc != null && scanner.isSubclassOf(ownerDesc, animLinearDesc));
    }

    private static void resolveNewsFeedGates(MappingContext ctx, DexScanner scanner, String mainTabsDesc) {
        String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        if (msgCtrlDesc == null || mainTabsDesc == null) return;

        Set<String> calledBoolMethods = new LinkedHashSet<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.codeOff == 0) continue;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    mainTabsDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    calledBoolMethods.add(ref.name);
                }
            }
        }
        if (calledBoolMethods.isEmpty()) return;

        String availMethod = null;
        Set<String> stringMatchedAvail = new LinkedHashSet<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && m.usesString("enabled") && m.usesString("disabled") && m.usesString("premium")) {
                stringMatchedAvail.add(m.name);
                if (availMethod == null && calledBoolMethods.contains(m.name)) {
                    availMethod = m.name;
                }
            }
        }
        String userConfigDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        // Fallback for forks (e.g. Forkgram 13.4.5+) that wrap isNewsFeedAvailable() with a custom toggle before calling the original method
        if (availMethod == null && !stringMatchedAvail.isEmpty()) {
            Set<String> wrapperCandidates = new LinkedHashSet<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0
                        || !calledBoolMethods.contains(m.name)
                        || "callsTabShown".equals(m.name)) {
                    continue;
                }
                boolean delegatesToAvail = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                    if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0
                            && stringMatchedAvail.contains(ref.name)) {
                        delegatesToAvail = true;
                        break;
                    }
                }
                if (!delegatesToAvail) continue;
                if (readsUserConfigBoolField(scanner, msgCtrlDesc, m, userConfigDesc)) {
                    continue;
                }
                wrapperCandidates.add(m.name);
            }
            if (wrapperCandidates.size() == 1) {
                availMethod = wrapperCandidates.iterator().next();
            }
        }
        if (availMethod == null) return;
        ctx.addMethod("MessagesController", "isNewsFeedAvailable", availMethod);

        String callsTabShownMethod = resolveCallsTabShownMethod(
                ctx, scanner, msgCtrlDesc, calledBoolMethods, availMethod, stringMatchedAvail);
        if (callsTabShownMethod != null) {
            ctx.addMethod("MessagesController", "callsTabShown", callsTabShownMethod);
        }

        String checkOptionalTabsMethod = resolveMainTabsCheckOptionalTabsMethod(
                ctx, scanner, mainTabsDesc, msgCtrlDesc, availMethod, callsTabShownMethod);
        if (checkOptionalTabsMethod != null) {
            ctx.addMethod("MainTabsActivity", "checkOptionalTabs", checkOptionalTabsMethod);
        }
    }

    private static boolean readsUserConfigBoolField(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m, String userConfigDesc) {
        if (userConfigDesc == null) return false;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                ownerDesc, m.name, m.paramDescs, userConfigDesc)) {
            if ("Z".equals(rf.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static String resolveCallsTabShownMethod(
            MappingContext ctx,
            DexScanner scanner,
            String msgCtrlDesc,
            Set<String> calledBoolMethods,
            String availMethod,
            Set<String> stringMatchedAvail) {
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "callsTabShown".equals(m.name)
                    && m.paramDescs.length == 0 && "Z".equals(m.returnDesc)) {
                return m.name;
            }
        }
        String userConfigDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0
                    || availMethod.equals(m.name)
                    || (stringMatchedAvail != null && stringMatchedAvail.contains(m.name))
                    || !calledBoolMethods.contains(m.name)) {
                continue;
            }
            boolean callsAvail = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ((availMethod.equals(ref.name)
                        || (stringMatchedAvail != null && stringMatchedAvail.contains(ref.name)))
                        && ref.paramDescs.length == 0
                        && "Z".equals(ref.returnDesc)) {
                    callsAvail = true;
                    break;
                }
            }
            if (!callsAvail) continue;
            if (userConfigDesc != null && !readsUserConfigBoolField(scanner, msgCtrlDesc, m, userConfigDesc)) {
                continue;
            }
            return m.name;
        }
        return null;
    }

    private static String resolveMainTabsCheckOptionalTabsMethod(
            MappingContext ctx,
            DexScanner scanner,
            String mainTabsDesc,
            String msgCtrlDesc,
            String availMethod,
            String callsTabShownMethod) {
        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (!m.isStatic && "checkOptionalTabs".equals(m.name)
                    && m.paramDescs.length == 0 && "V".equals(m.returnDesc)) {
                return m.name;
            }
        }
        String mappedOnResume = ctx.methodMap.get("MainTabsActivity#onResume");
        String mappedTabsPos = ctx.methodMap.get("MainTabsActivity#checkUi_tabsPosition");
        String mappedFadeView = ctx.methodMap.get("MainTabsActivity#checkUi_fadeView");
        String showFeedField = ctx.fieldMap.get("MainTabsActivity#showFeedTab");

        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)
                    || "onFragmentCreate".equals(m.name) || "onResume".equals(m.name)
                    || (mappedOnResume != null && mappedOnResume.equals(m.name))
                    || (mappedTabsPos != null && mappedTabsPos.equals(m.name))
                    || (mappedFadeView != null && mappedFadeView.equals(m.name))) {
                continue;
            }
            boolean callsAvail = false;
            boolean callsCallsShown = (callsTabShownMethod == null);
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    mainTabsDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    if (availMethod.equals(ref.name)) callsAvail = true;
                    if (callsTabShownMethod != null && callsTabShownMethod.equals(ref.name)) {
                        callsCallsShown = true;
                    }
                }
            }
            if (!callsAvail || !callsCallsShown) continue;

            boolean writesBoolField = false;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    mainTabsDesc, m.name, m.paramDescs, mainTabsDesc)) {
                if (!wf.isStatic && "Z".equals(wf.typeDesc)
                        && (showFeedField == null || showFeedField.equals(wf.name))) {
                    writesBoolField = true;
                    break;
                }
            }
            if (writesBoolField) {
                return m.name;
            }
        }
        return null;
    }

    private static String resolveMainTabsIndexToPosition(
            DexScanner scanner, String mainTabsDesc, String selectTabMethod) {
        if (selectTabMethod != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    mainTabsDesc, selectTabMethod, new String[]{"I", "Z"}, mainTabsDesc)) {
                if (ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0]) && "I".equals(ref.returnDesc)) {
                    return ref.name;
                }
            }
        }
        String single = null;
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.paramDescs.length == 1 && "I".equals(m.paramDescs[0]) && "I".equals(m.returnDesc)) {
                if ("indexToPosition".equals(m.name)) {
                    return m.name;
                }
                single = m.name;
                count++;
            }
        }
        return count == 1 ? single : null;
    }

}
