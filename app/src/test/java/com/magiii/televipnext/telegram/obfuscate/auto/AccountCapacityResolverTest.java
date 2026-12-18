package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.ControllersResolver;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.boolStrings;
import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.objStrings;
import static com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.voidStrings;
import static org.junit.Assert.assertEquals;

public class AccountCapacityResolverTest {

    @Test
    public void resolvesUserConfigInstanceArrayAndHasPremiumOnAccountsOnObfuscatedBuilds() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrl = "Lvc0;";
        String ucDesc = "La6c;";
        String ucArrDesc = "[La6c;";
        String userDesc = "Lorg/telegram/tgnet/TLRPC$User;";
        String tlObjDesc = "Lorg/telegram/tgnet/TLObject;";

        String sUserConfing = fix.addString("userconfing");
        String sOtherFlag = fix.addString("skipInactiveAccountsDisabled");

        fix.addClass(tlObjDesc, "Ljava/lang/Object;", 0x0401);
        fix.addClass(baseCtrl, "Ljava/lang/Object;", 0x0001);

        ClassSpec userCls = fix.addClass(userDesc, tlObjDesc, 0x0001);
        userCls.fields.add(new FieldSpec(userDesc, "C", "Z", 0x0001));
        for (int i = 0; i < 42; i++) {
            userCls.fields.add(new FieldSpec(userDesc, "f" + i, "I", 0x0001));
        }

        ClassSpec uc = fix.addClass(ucDesc, baseCtrl, 0x0011);
        uc.fields.add(new FieldSpec(ucDesc, "t0", "I", 0x0009));
        uc.fields.add(new FieldSpec(ucDesc, "u0", ucArrDesc, 0x0049));
        uc.fields.add(new FieldSpec(ucDesc, "a", "Ljava/lang/Object;", 0x0011));
        uc.fields.add(new FieldSpec(ucDesc, "c", userDesc, 0x0001));

        MethodSpec getInst = new MethodSpec(ucDesc, "h", new ProtoSpec(ucDesc, "I"), 0x0009, null, 2, 1);
        MethodSpec curUser = new MethodSpec(ucDesc, "g", new ProtoSpec(userDesc), 0x0001, null, 2, 1);
        MethodSpec isActivated = new MethodSpec(ucDesc, "o", new ProtoSpec("Z"), 0x0011, null, 2, 1);
        MethodSpec isPrem = new MethodSpec(ucDesc, "r", new ProtoSpec("Z"), 0x0011, null, 2, 1);
        MethodSpec distractorStatic = new MethodSpec(ucDesc, "t", new ProtoSpec("Z"), 0x0009, null, 2, 0);
        MethodSpec hasPrem = new MethodSpec(ucDesc, "p", new ProtoSpec("Z"), 0x0009, null, 3, 0);
        MethodSpec initPrefs = new MethodSpec(ucDesc, "m", new ProtoSpec("V"), 0x0001, null, 2, 1);
        uc.methods.addAll(Arrays.asList(getInst, curUser, isActivated, isPrem, distractorStatic, hasPrem, initPrefs));

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fUser = fix.fieldIdx.get(ucDesc + "#c:" + userDesc);
            int fLock = fix.fieldIdx.get(ucDesc + "#a:Ljava/lang/Object;");
            int mGetInst = fix.methIdx.get(ucDesc + "#h" + TinyDexFixture.protoKey(getInst.proto));
            int mIsPrem = fix.methIdx.get(ucDesc + "#r" + TinyDexFixture.protoKey(isPrem.proto));

            mList.add(getInst);
            cList.add(new short[]{0x0012, 0x0011});
            mList.add(curUser);
            cList.add(new short[]{0x0012, 0x0011});
            mList.add(isActivated);
            cList.add(new short[]{0x0054, (short) fLock, 0x0054, (short) fUser, 0x0012, 0x000f});
            mList.add(isPrem);
            cList.add(new short[]{0x0054, (short) fUser, 0x0012, 0x000f});
            mList.add(distractorStatic);
            cList.add(boolStrings(fix.strIdx.get(sOtherFlag)));
            mList.add(hasPrem);
            cList.add(new short[]{
                    0x0071, (short) mGetInst, 0x0000,
                    0x000c,
                    0x006e, (short) mIsPrem, 0x0000,
                    0x000a,
                    0x000f
            });
            mList.add(initPrefs);
            cList.add(voidStrings(fix.strIdx.get(sUserConfing)));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.TL_OBJECT, tlObjDesc);

        ControllersResolver.resolveControllers(ctx, scanner, baseCtrl, null, null, null);

        assertEquals("u0", ctx.fieldMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE)));
        assertEquals("r", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_IS_PREMIUM)));
        assertEquals("p", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_HAS_PREMIUM_ON_ACCOUNTS)));
    }

    @Test
    public void resolvesUserConfigSparseArrayInstanceAndNagramExtendedAccounts() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();
        String baseCtrl = "Lorg/telegram/messenger/a;";
        String ucDesc = "Lxbd;";
        String saDesc = "Landroid/util/SparseArray;";
        String superRemoteDesc = "Lel0;";
        String extDesc = "Lak4;";
        String fakeNoRemoteDesc = "Lfake0;";

        String sUserConfing = fix.addString("userconfing");
        String sNekoRemote = fix.addString("nekoremoteconfig");
        String sHex64 = fix.addString("[a-fA-F0-9]{64}");
        String sExtended = fix.addString("extended");
        String sClipboard = fix.addString("clipboard");

        fix.addClass(saDesc, "Ljava/lang/Object;", 0x0001);
        fix.addClass(baseCtrl, "Ljava/lang/Object;", 0x0001);

        ClassSpec uc = fix.addClass(ucDesc, baseCtrl, 0x0011);
        uc.fields.add(new FieldSpec(ucDesc, "t0", "I", 0x0009));
        uc.fields.add(new FieldSpec(ucDesc, "u0", saDesc, 0x0019));
        MethodSpec getInst = new MethodSpec(ucDesc, "h", new ProtoSpec(ucDesc, "I"), 0x0009, null, 2, 1);
        MethodSpec initPrefs = new MethodSpec(ucDesc, "r", new ProtoSpec("V"), 0x0001, null, 2, 1);
        uc.methods.addAll(Arrays.asList(getInst, initPrefs));

        ClassSpec superRemote = fix.addClass(superRemoteDesc, "Ljava/lang/Object;", 0x0401);
        MethodSpec superClinit = new MethodSpec(superRemoteDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        superRemote.methods.add(superClinit);

        ClassSpec extCls = fix.addClass(extDesc, superRemoteDesc, 0x0011);
        MethodSpec extClinit = new MethodSpec(extDesc, "<clinit>", new ProtoSpec("V"), 0x10008, null, 2, 0);
        MethodSpec extKey = new MethodSpec(extDesc, "a", new ProtoSpec("Ljava/lang/String;"), 0x0011, null, 2, 1);
        MethodSpec extCheck = new MethodSpec(extDesc, "i", new ProtoSpec("Z", "Z"), 0x0011, null, 3, 2);
        extCls.methods.addAll(Arrays.asList(extClinit, extKey, extCheck));

        ClassSpec fakeCls = fix.addClass(fakeNoRemoteDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec fakeM = new MethodSpec(fakeNoRemoteDesc, "z", new ProtoSpec("Z", "Z"), 0x0001, null, 2, 2);
        fakeCls.methods.add(fakeM);

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            int fSparse = fix.fieldIdx.get(ucDesc + "#u0:" + saDesc);
            mList.add(getInst);
            cList.add(new short[]{0x0062, (short) fSparse, 0x0011});
            mList.add(initPrefs);
            cList.add(voidStrings(fix.strIdx.get(sUserConfing)));
            mList.add(superClinit);
            cList.add(voidStrings(fix.strIdx.get(sNekoRemote)));
            mList.add(extClinit);
            cList.add(voidStrings(fix.strIdx.get(sHex64)));
            mList.add(extKey);
            cList.add(objStrings(fix.strIdx.get(sExtended)));
            mList.add(extCheck);
            cList.add(boolStrings(fix.strIdx.get(sClipboard)));
            mList.add(fakeM);
            cList.add(boolStrings(fix.strIdx.get(sHex64), fix.strIdx.get(sExtended)));
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());

        ControllersResolver.resolveControllers(ctx, scanner, baseCtrl, null, null, null);

        assertEquals("u0", ctx.fieldMap.get(MappingKeys.memberKey(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE)));
        assertEquals("ak4", ctx.classMap.get(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS));
        assertEquals("i", ctx.methodMap.get(MappingKeys.memberKey(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, MappingKeys.METHOD_CHECK)));
    }
}
