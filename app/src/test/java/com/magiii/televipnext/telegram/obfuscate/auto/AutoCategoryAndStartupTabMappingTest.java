package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetConstructorResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiDialogsResolver;

import org.junit.Test;

import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Synthetic obfuscated-DEX verification for Unit F AutoMapping targets:
 * {@code DialogsActivity#updateTabsMetadata}, {@code DialogsActivity#filterTabsView},
 * {@code DialogsActivity#scrollToFolder}, {@code FilterTabsView#scrollToTab},
 * {@code FilterTabsView$Tab#id}, {@code MessagesController$DialogFilter} + fields,
 * {@code MessagesController} folder members, {@code MessagesStorage#deleteDialogFilterInternal},
 * {@code NotificationCenter#dialogFiltersUpdated}, and {@code TLRPC$DialogFilter} title/booleans.
 */
public class AutoCategoryAndStartupTabMappingTest {

    @Test
    public void resolvesObfuscatedFolderAndStartupTabTargets() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String daDesc = "Lda0;";
        String ftvDesc = "Lftv0;";
        String ftvSubDesc = "LftvSub0;";
        String tabDesc = "Ltab0;";
        String mcDesc = "Lmc0;";
        String msDesc = "Lms0;";
        String dfDesc = "Ldf0;";
        String ncDesc = "Lnc0;";
        String delDesc = "Ldel0;";
        String dlgDesc = "Ldlg0;";
        String accDesc = "Lacc0;";

        fix.addClass("Landroid/widget/FrameLayout;", "Ljava/lang/Object;", 0x0001);
        ClassSpec arrList = fix.addClass("Ljava/util/ArrayList;", "Ljava/lang/Object;", 0x0001);
        MethodSpec alClear = new MethodSpec("Ljava/util/ArrayList;", "clear", new ProtoSpec("V"),
                0x0001, new short[]{0x000e}, 1, 1);
        arrList.methods.add(alClear);

        ClassSpec sparseArr = fix.addClass("Landroid/util/SparseArray;", "Ljava/lang/Object;", 0x0001);
        MethodSpec saRemove = new MethodSpec("Landroid/util/SparseArray;", "remove", new ProtoSpec("V", "I"),
                0x0001, new short[]{0x000e}, 2, 2);
        sparseArr.methods.add(saRemove);

        fix.addClass(dlgDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(accDesc, "Ljava/lang/Object;", 0x0001);

        // NotificationCenter with obfuscated static int dialogFiltersUpdated
        ClassSpec nc = fix.addClass(ncDesc, "Ljava/lang/Object;", 0x0001);
        nc.fields.add(new FieldSpec(ncDesc, "O2", "I", 0x0009));

        // FilterTabsViewDelegate interface-like class
        ClassSpec del = fix.addClass(delDesc, "Ljava/lang/Object;", 0x0001);
        del.methods.add(new MethodSpec(delDesc, "a", new ProtoSpec("V", "F"), 0x0001, new short[]{0x000e}, 2, 2));
        del.methods.add(new MethodSpec(delDesc, "b", new ProtoSpec("I", "I"), 0x0001, new short[]{0x0012, 0x000f}, 2, 2));
        del.methods.add(new MethodSpec(delDesc, "c", new ProtoSpec("V", "I", "I"), 0x0001, new short[]{0x000e}, 3, 3));
        del.methods.add(new MethodSpec(delDesc, "d", new ProtoSpec("Z"), 0x0001, new short[]{0x0012, 0x000f}, 1, 1));
        del.methods.add(new MethodSpec(delDesc, "e", new ProtoSpec("V"), 0x0001, new short[]{0x000e}, 1, 1));

        // FilterTabsView$Tab with obfuscated id field 'a'
        ClassSpec tab = fix.addClass(tabDesc, "Ljava/lang/Object;", 0x0001);
        tab.fields.add(new FieldSpec(tabDesc, "a", "I", 0x0001));

        // FilterTabsView with custom addTab arity (9 args -> exercises structural updateTabsMetadata fallback)
        ClassSpec ftv = fix.addClass(ftvDesc, "Landroid/widget/FrameLayout;", 0x0001);
        ftv.fields.add(new FieldSpec(ftvDesc, "h", "Ljava/util/ArrayList;", 0x0001));
        ftv.fields.add(new FieldSpec(ftvDesc, "del", delDesc, 0x0001));
        MethodSpec ftvAddCustom = new MethodSpec(ftvDesc, "d",
                new ProtoSpec("V", "I", "I", "Ljava/lang/String;", "Ljava/util/ArrayList;", "Z", "Z", "Z", "I", "I"),
                0x0001, new short[]{0x000e}, 10, 10);
        MethodSpec ftvScrollToTab = new MethodSpec(ftvDesc, "i", new ProtoSpec("V", tabDesc, "I"),
                0x0001, null, 3, 3);
        MethodSpec ftvHasTab = new MethodSpec(ftvDesc, "k", new ProtoSpec("Z", "I"),
                0x0001, new short[]{0x0012, 0x000f}, 2, 2);
        MethodSpec ftvSetEditing = new MethodSpec(ftvDesc, "m", new ProtoSpec("V", "Z"),
                0x0001, new short[]{0x000e}, 2, 2);
        ftv.methods.add(ftvAddCustom);
        ftv.methods.add(ftvScrollToTab);
        ftv.methods.add(ftvHasTab);
        ftv.methods.add(ftvSetEditing);

        // Anonymous subclass of FilterTabsView used as field type in DialogsActivity (like official 13.4.6)
        fix.addClass(ftvSubDesc, ftvDesc, 0x0001);

        // Obfuscated MessagesController$DialogFilter (Ld87; style)
        ClassSpec df = fix.addClass(dfDesc, "Ljava/lang/Object;", 0x0001);
        df.fields.add(new FieldSpec(dfDesc, "a", "I", 0x0001));                      // id
        df.fields.add(new FieldSpec(dfDesc, "b", "Ljava/lang/String;", 0x0001));     // name
        df.fields.add(new FieldSpec(dfDesc, "c", "Ljava/util/ArrayList;", 0x0001));  // entities
        df.fields.add(new FieldSpec(dfDesc, "d", "I", 0x0001));                      // unreadCount
        df.fields.add(new FieldSpec(dfDesc, "f", "I", 0x0001));                      // order
        df.fields.add(new FieldSpec(dfDesc, "g", "I", 0x0001));                      // flags
        df.fields.add(new FieldSpec(dfDesc, "h", "Ljava/util/ArrayList;", 0x0001));  // alwaysShow
        df.fields.add(new FieldSpec(dfDesc, "i", "Ljava/util/ArrayList;", 0x0001));  // neverShow
        df.fields.add(new FieldSpec(dfDesc, "k", "Ljava/util/ArrayList;", 0x0001));  // dialogs
        df.fields.add(new FieldSpec(dfDesc, "l", "Ljava/util/ArrayList;", 0x0001));  // dialogsForward
        df.fields.add(new FieldSpec(dfDesc, "m", "I", 0x0001));                      // color
        df.fields.add(new FieldSpec(dfDesc, "o", "I", 0x0001));                      // localId
        MethodSpec dfInit = new MethodSpec(dfDesc, "<init>", new ProtoSpec("V"), 0x10001, null, 2, 1);
        MethodSpec dfIsDef = new MethodSpec(dfDesc, "d", new ProtoSpec("Z"), 0x0001, null, 2, 1);
        MethodSpec dfIncludes = new MethodSpec(dfDesc, "b", new ProtoSpec("Z", accDesc, "J", dlgDesc, "Z"),
                0x0001, null, 6, 6);
        df.methods.add(dfInit);
        df.methods.add(dfIsDef);
        df.methods.add(dfIncludes);

        // Obfuscated MessagesController
        ClassSpec mc = fix.addClass(mcDesc, "Ljava/lang/Object;", 0x0001);
        mc.fields.add(new FieldSpec(mcDesc, "I0", "Ljava/util/ArrayList;", 0x0001));      // dialogFilters
        mc.fields.add(new FieldSpec(mcDesc, "L0", "Landroid/util/SparseArray;", 0x0001)); // dialogFiltersById
        mc.fields.add(new FieldSpec(mcDesc, "N", "[" + dfDesc, 0x0001));                  // selectedDialogFilter
        MethodSpec mcGetFilters = new MethodSpec(mcDesc, "T0", new ProtoSpec("Ljava/util/ArrayList;"),
                0x0001, new short[]{0x0012, 0x0011}, 2, 1);
        MethodSpec mcRemoveFilter = new MethodSpec(mcDesc, "t4", new ProtoSpec("V", dfDesc),
                0x0001, null, 4, 2);
        MethodSpec mcUpdateFilterDlgs = new MethodSpec(mcDesc, "A5", new ProtoSpec("V", dfDesc),
                0x0001, null, 4, 2);
        mc.methods.add(mcGetFilters);
        mc.methods.add(mcRemoveFilter);
        mc.methods.add(mcUpdateFilterDlgs);

        // Obfuscated MessagesStorage with saveDialogFilterInternal (insns >= 250) and deleteDialogFilterInternal (insns >= 60)
        ClassSpec ms = fix.addClass(msDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec msSaveInt = new MethodSpec(msDesc, "z1", new ProtoSpec("V", dfDesc, "Z"),
                0x0001, null, 4, 3);
        MethodSpec msDelInt = new MethodSpec(msDesc, "D", new ProtoSpec("V", dfDesc),
                0x0001, null, 4, 2);
        ms.methods.add(msSaveInt);
        ms.methods.add(msDelInt);

        // Obfuscated DialogsActivity
        ClassSpec da = fix.addClass(daDesc, "Ljava/lang/Object;", 0x0001);
        da.fields.add(new FieldSpec(daDesc, "A0", ftvSubDesc, 0x0001));
        MethodSpec daUpdTabs = new MethodSpec(daDesc, "s5", new ProtoSpec("V", "Z", "Z"),
                0x0001, null, 4, 3);
        MethodSpec daScrollFolder = new MethodSpec(daDesc, "Q4", new ProtoSpec("V", "I"),
                0x0001, null, 4, 2);
        da.methods.add(daUpdTabs);
        da.methods.add(daScrollFolder);

        fix.delayedCode.add(() -> {
            int fTabId = fix.fieldIdx.get(tabDesc + "#a:I");
            ftvScrollToTab.insns = new short[]{
                    0x1052, (short) fTabId, // iget v0, v1, tab.a
                    0x000e
            };

            int fDfLocal = fix.fieldIdx.get(dfDesc + "#o:I");
            dfInit.insns = new short[]{
                    0x0012,
                    0x0059, (short) fDfLocal, // iput v0, v0, df.o
                    0x000e
            };

            int fDfId = fix.fieldIdx.get(dfDesc + "#a:I");
            dfIsDef.insns = new short[]{
                    0x0052, (short) fDfId, // iget v0, v0, df.a
                    0x000f
            };

            int fDfFlags = fix.fieldIdx.get(dfDesc + "#g:I");
            dfIncludes.insns = new short[]{
                    0x0052, (short) fDfFlags,
                    0x0052, (short) fDfFlags,
                    0x0052, (short) fDfFlags,
                    0x0052, (short) fDfFlags,
                    0x0052, (short) fDfFlags,
                    0x000f
            };

            int fMcList = fix.fieldIdx.get(mcDesc + "#I0:Ljava/util/ArrayList;");
            int fMcById = fix.fieldIdx.get(mcDesc + "#L0:Landroid/util/SparseArray;");
            int fNcUpd = fix.fieldIdx.get(ncDesc + "#O2:I");
            int mSaRem = fix.methIdx.get("Landroid/util/SparseArray;#remove" + TinyDexFixture.protoKey(saRemove.proto));
            mcRemoveFilter.insns = new short[]{
                    0x0054, (short) fMcList,
                    0x0054, (short) fMcById,
                    0x1052, (short) fDfId,
                    0x0060, (short) fNcUpd, // sget v0, nc.O2
                    0x206e, (short) mSaRem, 0x0010,
                    0x000e
            };

            int fDfDialogs = fix.fieldIdx.get(dfDesc + "#k:Ljava/util/ArrayList;");
            int mAlClear = fix.methIdx.get("Ljava/util/ArrayList;#clear" + TinyDexFixture.protoKey(alClear.proto));
            mcUpdateFilterDlgs.insns = new short[]{
                    0x1054, (short) fDfDialogs,
                    0x106e, (short) mAlClear, 0x0000,
                    0x000e
            };

            int fDfOrder = fix.fieldIdx.get(dfDesc + "#f:I");
            int fDfUnread = fix.fieldIdx.get(dfDesc + "#d:I");
            int fDfColor = fix.fieldIdx.get(dfDesc + "#m:I");
            int fDfName = fix.fieldIdx.get(dfDesc + "#b:Ljava/lang/String;");
            short[] saveCode = new short[260];
            int p = 0;
            saveCode[p++] = 0x1052; saveCode[p++] = (short) fDfId;
            saveCode[p++] = 0x1052; saveCode[p++] = (short) fDfOrder;
            saveCode[p++] = 0x1052; saveCode[p++] = (short) fDfUnread;
            saveCode[p++] = 0x1052; saveCode[p++] = (short) fDfFlags;
            saveCode[p++] = 0x1054; saveCode[p++] = (short) fDfName;
            saveCode[p++] = 0x1052; saveCode[p++] = (short) fDfColor;
            saveCode[saveCode.length - 1] = 0x000e;
            msSaveInt.insns = saveCode;

            short[] delCode = new short[70];
            delCode[0] = 0x1052; delCode[1] = (short) fDfId;
            delCode[delCode.length - 1] = 0x000e;
            msDelInt.insns = delCode;

            int mGetF = fix.methIdx.get(mcDesc + "#T0" + TinyDexFixture.protoKey(mcGetFilters.proto));
            int mFtvScroll = fix.methIdx.get(ftvDesc + "#i" + TinyDexFixture.protoKey(ftvScrollToTab.proto));
            int mFtvHas = fix.methIdx.get(ftvDesc + "#k" + TinyDexFixture.protoKey(ftvHasTab.proto));
            daUpdTabs.insns = new short[]{
                    0x106e, (short) mGetF, 0x0000,
                    0x206e, (short) mFtvHas, 0x0010,
                    0x000e
            };
            short[] scrollCode = new short[80];
            scrollCode[0] = 0x306e; scrollCode[1] = (short) mFtvScroll; scrollCode[2] = 0x0010;
            scrollCode[scrollCode.length - 1] = 0x000e;
            daScrollFolder.insns = scrollCode;
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        ctx.addClass(ClassNames.MESSAGES_CONTROLLER, mcDesc);
        ctx.addClass(ClassNames.MESSAGES_STORAGE, msDesc);
        ctx.addClass(ClassNames.NOTIFICATION_CENTER, ncDesc);
        ctx.addClass(ClassNames.DIALOGS_ACTIVITY, daDesc);
        ctx.addClass(ClassNames.FILTER_TABS_VIEW, ftvDesc);
        ctx.addMethod("FilterTabsView", "scrollToTab", "i");
        ctx.addClass(ClassNames.FILTER_TABS_VIEW_TAB, tabDesc);
        ctx.addField("FilterTabsView$Tab", "id", "a");
        ctx.addMethod("MessagesController", "getDialogFilters", "T0");

        UiDialogsResolver.resolveDialogFolderAndTabTargets(ctx, scanner, daDesc, ftvDesc, mcDesc);
        UiDialogsResolver.resolveDialogFiltersNotification(ctx, scanner);

        assertEquals("A0", ctx.fieldMap.get("DialogsActivity#filterTabsView"));
        assertEquals("Q4", ctx.methodMap.get("DialogsActivity#scrollToFolder"));
        assertEquals("df0", ctx.classMap.get(ClassNames.DIALOG_FILTER));
        assertEquals("d", ctx.methodMap.get("DialogFilter#isDefault"));
        assertEquals("a", ctx.fieldMap.get("DialogFilter#id"));
        assertEquals("b", ctx.fieldMap.get("DialogFilter#name"));
        assertEquals("g", ctx.fieldMap.get("DialogFilter#flags"));
        assertEquals("o", ctx.fieldMap.get("DialogFilter#localId"));
        assertEquals("f", ctx.fieldMap.get("DialogFilter#order"));
        assertEquals("d", ctx.fieldMap.get("DialogFilter#unreadCount"));
        assertEquals("m", ctx.fieldMap.get("DialogFilter#color"));
        assertEquals("k", ctx.fieldMap.get("DialogFilter#dialogs"));
        assertEquals("I0", ctx.fieldMap.get("MessagesController#dialogFilters"));
        assertEquals("L0", ctx.fieldMap.get("MessagesController#dialogFiltersById"));
        assertEquals("t4", ctx.methodMap.get("MessagesController#removeFilter"));
        assertEquals("A5", ctx.methodMap.get("MessagesController#updateFilterDialogs"));
        assertEquals("D", ctx.methodMap.get("MessagesStorage#deleteDialogFilterInternal"));
        assertEquals("O2", ctx.fieldMap.get("NotificationCenter#dialogFiltersUpdated"));
        assertTrue(ctx.missedSymbols.isEmpty());
    }

    @Test
    public void resolvesObfuscatedTlDialogFilterTitleAndBooleanFields() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String tlObjDesc = "Ltlo0;";
        String outSdDesc = "Losd0;";
        String tweDesc = "Ltwe0;";
        String baseDesc = "LtdfBase0;";
        String subDesc = "LtdfSub0;";

        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(outSdDesc, "Ljava/lang/Object;", 0x0001);
        ClassSpec twe = fix.addClass(tweDesc, tlObjDesc, 0x0001);
        twe.fields.add(new FieldSpec(tweDesc, "a", "Ljava/lang/String;", 0x0001));
        MethodSpec tweSer = new MethodSpec(tweDesc, "serializeToStream", new ProtoSpec("V", outSdDesc),
                0x0001, null, 3, 2);
        twe.methods.add(tweSer);

        ClassSpec base = fix.addClass(baseDesc, tlObjDesc, 0x0001);
        base.fields.add(new FieldSpec(baseDesc, "a", "I", 0x0001)); // flags
        base.fields.add(new FieldSpec(baseDesc, "b", "Z", 0x0001)); // contacts
        base.fields.add(new FieldSpec(baseDesc, "c", "Z", 0x0001)); // non_contacts
        base.fields.add(new FieldSpec(baseDesc, "d", "Z", 0x0001)); // groups
        base.fields.add(new FieldSpec(baseDesc, "e", "Z", 0x0001)); // broadcasts
        base.fields.add(new FieldSpec(baseDesc, "f", "Z", 0x0001)); // bots
        base.fields.add(new FieldSpec(baseDesc, "g", "Z", 0x0001)); // exclude_muted
        base.fields.add(new FieldSpec(baseDesc, "h", "Z", 0x0001)); // exclude_read
        base.fields.add(new FieldSpec(baseDesc, "i", "Z", 0x0001)); // exclude_archived
        base.fields.add(new FieldSpec(baseDesc, "j", "Z", 0x0001)); // title_noanimate
        base.fields.add(new FieldSpec(baseDesc, "k", "I", 0x0001)); // id
        base.fields.add(new FieldSpec(baseDesc, "l", tweDesc, 0x0001)); // title
        base.fields.add(new FieldSpec(baseDesc, "n", "I", 0x0001)); // color
        base.fields.add(new FieldSpec(baseDesc, "o", "Ljava/util/ArrayList;", 0x0001)); // pinned_peers
        base.fields.add(new FieldSpec(baseDesc, "p", "Ljava/util/ArrayList;", 0x0001)); // include_peers
        base.fields.add(new FieldSpec(baseDesc, "q", "Ljava/util/ArrayList;", 0x0001)); // exclude_peers

        ClassSpec sub = fix.addClass(subDesc, baseDesc, 0x0001);
        MethodSpec subSer = new MethodSpec(subDesc, "serializeToStream", new ProtoSpec("V", outSdDesc),
                0x0001, null, 3, 2);
        sub.methods.add(subSer);

        fix.delayedCode.add(() -> {
            // const v0, 0x751f3146 (TL_textWithEntities ctor)
            tweSer.insns = new short[]{
                    0x0014, 0x3146, 0x751f,
                    0x000e
            };
            // const v0, 0xaa472651 (TL_dialogFilter ctor) + read all fields in TL serialize order
            int fFlags = fix.fieldIdx.get(baseDesc + "#a:I");
            int fId = fix.fieldIdx.get(baseDesc + "#k:I");
            int fColor = fix.fieldIdx.get(baseDesc + "#n:I");
            int fb = fix.fieldIdx.get(baseDesc + "#b:Z");
            int fc = fix.fieldIdx.get(baseDesc + "#c:Z");
            int fd = fix.fieldIdx.get(baseDesc + "#d:Z");
            int fe = fix.fieldIdx.get(baseDesc + "#e:Z");
            int ff = fix.fieldIdx.get(baseDesc + "#f:Z");
            int fg = fix.fieldIdx.get(baseDesc + "#g:Z");
            int fh = fix.fieldIdx.get(baseDesc + "#h:Z");
            int fi = fix.fieldIdx.get(baseDesc + "#i:Z");
            int fj = fix.fieldIdx.get(baseDesc + "#j:Z");
            int fl = fix.fieldIdx.get(baseDesc + "#l:" + tweDesc);
            int fo = fix.fieldIdx.get(baseDesc + "#o:Ljava/util/ArrayList;");
            int fp = fix.fieldIdx.get(baseDesc + "#p:Ljava/util/ArrayList;");
            int fq = fix.fieldIdx.get(baseDesc + "#q:Ljava/util/ArrayList;");
            subSer.insns = new short[]{
                    0x0014, 0x2651, (short) 0xaa47,
                    0x0052, (short) fFlags,
                    0x0055, (short) fb,
                    0x0055, (short) fc,
                    0x0055, (short) fd,
                    0x0055, (short) fe,
                    0x0055, (short) ff,
                    0x0055, (short) fg,
                    0x0055, (short) fh,
                    0x0055, (short) fi,
                    0x0055, (short) fj,
                    0x0052, (short) fId,
                    0x0054, (short) fl,
                    0x0054, (short) fo,
                    0x0054, (short) fp,
                    0x0054, (short) fq,
                    0x0052, (short) fColor,
                    0x000e
            };
        });

        DexScanner scanner = fix.buildAndOpen();
        MappingContext ctx = new MappingContext(
                new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>());
        TgnetConstructorResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObjDesc);

        assertEquals("l", ctx.fieldMap.get("TLRPC$DialogFilter#title"));
        assertEquals("b", ctx.fieldMap.get("TLRPC$DialogFilter#contacts"));
        assertEquals("c", ctx.fieldMap.get("TLRPC$DialogFilter#non_contacts"));
        assertEquals("d", ctx.fieldMap.get("TLRPC$DialogFilter#groups"));
        assertEquals("e", ctx.fieldMap.get("TLRPC$DialogFilter#broadcasts"));
        assertEquals("f", ctx.fieldMap.get("TLRPC$DialogFilter#bots"));
        assertEquals("g", ctx.fieldMap.get("TLRPC$DialogFilter#exclude_muted"));
        assertEquals("h", ctx.fieldMap.get("TLRPC$DialogFilter#exclude_read"));
        assertEquals("i", ctx.fieldMap.get("TLRPC$DialogFilter#exclude_archived"));
        assertTrue(ctx.missedSymbols.isEmpty());
    }
}
