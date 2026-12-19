package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ClassSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.FieldSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.MethodSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.TinyDexFixture.ProtoSpec;
import com.magiii.televipnext.telegram.obfuscate.auto.core.BaseFragmentResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.core.MediaResolver;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Verifies AutoMap resolution of extended upload throughput, slowNetwork bypass, and concurrent
 * small-upload queue symbols across R8-inlined and D8-delegated lambda shapes.
 */
public class UploadSpeedMappingTest {

    private static short[] padWithNops(short[] prefix, int targetLen) {
        int len = Math.max(prefix.length + 1, targetLen);
        short[] out = new short[len];
        System.arraycopy(prefix, 0, out, 0, prefix.length);
        out[len - 1] = 0x000e; // return-void
        return out;
    }

    @Test
    public void resolvesR8UploadOperationFileLoaderAndSlowNetworkMembers() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();

        String appImplDesc = "Lorg/telegram/messenger/ApplicationLoaderImpl;";
        String appDesc = "Lorg/telegram/messenger/a;";
        String netInfoDesc = "Landroid/net/NetworkInfo;";
        String fuoDesc = "Lo94;";
        String flDesc = "Lb84;";
        String dqDesc = "Lhk3;";
        String runDesc = "Lx74;";

        fix.addString("uploadinfo");
        fix.addString("_uploaded");
        fix.addString("_size");

        // Stub NetworkInfo#getSubtype()I
        ClassSpec netInfo = fix.addClass(netInfoDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec getSubtype = new MethodSpec(netInfoDesc, "getSubtype", new ProtoSpec("I"), 0x0001, new short[]{0x0012, 0x000f}, 2, 1);
        netInfo.methods.add(getSubtype);

        // ApplicationLoaderImpl extends Lorg/telegram/messenger/a;
        fix.addClass(appImplDesc, appDesc, 0x0001);
        ClassSpec app = fix.addClass(appDesc, "Landroid/app/Application;", 0x0001);
        app.fields.add(new FieldSpec(appDesc, "b", "Landroid/content/Context;", 0x0009));
        MethodSpec appDecoy = new MethodSpec(appDesc, "p", new ProtoSpec("Z"), 0x0009, new short[]{0x0012, 0x000f}, 2, 0);
        MethodSpec appIsSlow = new MethodSpec(appDesc, "o", new ProtoSpec("Z"), 0x0009, null, 2, 0);
        app.methods.addAll(Arrays.asList(appDecoy, appIsSlow));

        // DispatchQueue2 (Lhk3;) with BOTH cancelRunnable (a) and postRunnable (b) taking (Runnable)V
        ClassSpec dq = fix.addClass(dqDesc, "Ljava/lang/Thread;", 0x0011);
        MethodSpec dqCancel = new MethodSpec(dqDesc, "a", new ProtoSpec("V", "Ljava/lang/Runnable;"), 0x0011, new short[]{0x000e}, 2, 2);
        MethodSpec dqPost = new MethodSpec(dqDesc, "b", new ProtoSpec("V", "Ljava/lang/Runnable;"), 0x0011, new short[]{0x000e}, 2, 2);
        dq.methods.addAll(Arrays.asList(dqCancel, dqPost));

        // FileUploadOperation (Lo94;) matching telegram-13-4-6.apk R8 layout
        ClassSpec fuo = fix.addClass(fuoDesc, "Ljava/lang/Object;", 0x0001);
        fuo.fields.add(new FieldSpec(fuoDesc, "e", "I", 0x0001));                      // maxRequestsCount
        fuo.fields.add(new FieldSpec(fuoDesc, "f", "B", 0x0001));                      // uploadConnectionsCount (R8 byte!)
        fuo.fields.add(new FieldSpec(fuoDesc, "g", "[I", 0x0011));                     // uploadRequestsPerConnection
        fuo.fields.add(new FieldSpec(fuoDesc, "h", "I", 0x0001));                      // uploadChunkSize
        fuo.fields.add(new FieldSpec(fuoDesc, "i", "Z", 0x0001));                      // slowNetwork
        fuo.fields.add(new FieldSpec(fuoDesc, "j", "Ljava/util/ArrayList;", 0x0001));  // freeRequestIvs
        fuo.fields.add(new FieldSpec(fuoDesc, "n", "[B", 0x0001));                     // readBuffer
        fuo.fields.add(new FieldSpec(fuoDesc, "B", "Z", 0x0011));                      // isEncrypted
        fuo.fields.add(new FieldSpec(fuoDesc, "P", "Z", 0x0001));                      // isLastPart/written in both init & start
        fuo.fields.add(new FieldSpec(fuoDesc, "J", "Z", 0x0001));                      // started (written in start)

        MethodSpec fuoInit = new MethodSpec(
                fuoDesc, "<init>", new ProtoSpec("V", "I", "I", "J", "Ljava/lang/String;", "Z"), 0x10001, null, 8, 7);
        MethodSpec fuoCalc = new MethodSpec(fuoDesc, "a", new ProtoSpec("V"), 0x0011, null, 4, 1);
        MethodSpec fuoCleanup = new MethodSpec(fuoDesc, "b", new ProtoSpec("V"), 0x0011, null, 4, 1);
        MethodSpec fuoStartOp = new MethodSpec(fuoDesc, "c", new ProtoSpec("V"), 0x0011, new short[]{0x000e}, 2, 1);
        MethodSpec fuoStartReq = new MethodSpec(fuoDesc, "d", new ProtoSpec("V"), 0x0011, null, 4, 1);
        fuo.methods.addAll(Arrays.asList(fuoInit, fuoCalc, fuoCleanup, fuoStartOp, fuoStartReq));

        // FileLoader (Lb84;)
        ClassSpec fl = fix.addClass(flDesc, "Ljava/lang/Object;", 0x0001);
        fl.fields.add(new FieldSpec(flDesc, "K", dqDesc, 0x0009));                     // fileLoaderQueue
        fl.fields.add(new FieldSpec(flDesc, "currentAccount", "I", 0x0001));           // read-only distractor
        fl.fields.add(new FieldSpec(flDesc, "f", "Ljava/util/LinkedList;", 0x0001));   // uploadSmallOperationQueue
        fl.fields.add(new FieldSpec(flDesc, "e", "Ljava/util/LinkedList;", 0x0001));   // uploadOperationQueue
        fl.fields.add(new FieldSpec(flDesc, "s", "I", 0x0001));                        // currentUploadSmallOperationsCount
        fl.fields.add(new FieldSpec(flDesc, "r", "I", 0x0001));                        // currentUploadOperationsCount
        MethodSpec flUpload = new MethodSpec(
                flDesc, "i0", new ProtoSpec("V", "Ljava/lang/String;", "Z", "Z", "J", "I", "Z"), 0x0011, null, 8, 8);
        fl.methods.add(flUpload);

        // R8-inlined uploadFile Runnable (Lx74;)
        ClassSpec runner = fix.addClass(runDesc, "Ljava/lang/Object;", 0x1011);
        MethodSpec runInit = new MethodSpec(runDesc, "<init>", new ProtoSpec("V"), 0x10001, new short[]{0x000e}, 2, 1);
        MethodSpec runMethod = new MethodSpec(runDesc, "run", new ProtoSpec("V"), 0x0011, null, 4, 1);
        runner.methods.addAll(Arrays.asList(runInit, runMethod));

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(getSubtype);
            cList.add(getSubtype.insns);

            mList.add(appDecoy);
            cList.add(appDecoy.insns);

            mList.add(appIsSlow);
            cList.add(new short[]{
                    0x006e, (short) (int) fix.methIdx.get(netInfoDesc + "#getSubtype[]->I"), 0x0000,
                    0x000f
            });

            mList.add(dqCancel);
            cList.add(dqCancel.insns);
            mList.add(dqPost);
            cList.add(dqPost.insns);

            // FileUploadOperation.<init>: writes g:[I, B:Z (isEncrypted), P:Z
            mList.add(fuoInit);
            cList.add(new short[]{
                    0x005b, (short) (int) fix.fieldIdx.get(fuoDesc + "#g:[I"),
                    0x005c, (short) (int) fix.fieldIdx.get(fuoDesc + "#B:Z"),
                    0x005c, (short) (int) fix.fieldIdx.get(fuoDesc + "#P:Z"),
                    0x000e
            });

            // calcTotalPartsCount (a): 45 insns, reads h:I twice
            mList.add(fuoCalc);
            cList.add(padWithNops(new short[]{
                    0x0052, (short) (int) fix.fieldIdx.get(fuoDesc + "#h:I"),
                    0x0052, (short) (int) fix.fieldIdx.get(fuoDesc + "#h:I")
            }, 45));

            // cleanup (b): uses "uploadinfo", "_uploaded", "_size"
            mList.add(fuoCleanup);
            cList.add(new short[]{
                    0x001a, (short) (int) fix.strIdx.get("uploadinfo"),
                    0x001a, (short) (int) fix.strIdx.get("_uploaded"),
                    0x001a, (short) (int) fix.strIdx.get("_size"),
                    0x000e
            });

            mList.add(fuoStartOp);
            cList.add(fuoStartOp.insns);

            // startUploadRequest (d): >400 insns, writes J:Z, P:Z, h:I, e:I, f:B, j:ArrayList, n:[B; reads i:Z twice
            mList.add(fuoStartReq);
            cList.add(padWithNops(new short[]{
                    0x005c, (short) (int) fix.fieldIdx.get(fuoDesc + "#J:Z"),
                    0x005c, (short) (int) fix.fieldIdx.get(fuoDesc + "#P:Z"),
                    0x0055, (short) (int) fix.fieldIdx.get(fuoDesc + "#i:Z"),
                    0x0055, (short) (int) fix.fieldIdx.get(fuoDesc + "#i:Z"),
                    0x0059, (short) (int) fix.fieldIdx.get(fuoDesc + "#h:I"),
                    0x0059, (short) (int) fix.fieldIdx.get(fuoDesc + "#e:I"),
                    0x005d, (short) (int) fix.fieldIdx.get(fuoDesc + "#f:B"),
                    0x005b, (short) (int) fix.fieldIdx.get(fuoDesc + "#j:Ljava/util/ArrayList;"),
                    0x005b, (short) (int) fix.fieldIdx.get(fuoDesc + "#n:[B")
            }, 420));

            // FileLoader.i0: reads static K:Lhk3;, constructs Lx74;, calls Lhk3;.b(Runnable)V (NOT a!)
            mList.add(flUpload);
            cList.add(new short[]{
                    0x0062, (short) (int) fix.fieldIdx.get(flDesc + "#K:" + dqDesc),
                    0x0070, (short) (int) fix.methIdx.get(runDesc + "#<init>[]->V"), 0x0000,
                    0x006e, (short) (int) fix.methIdx.get(dqDesc + "#b[Ljava/lang/Runnable;]->V"), 0x0000,
                    0x000e
            });

            mList.add(runInit);
            cList.add(runInit.insns);

            // Lx74;.run: reads currentAccount (distractor), writes s:I (small count), invokes o94.c(), reads f:LinkedList, then writes r:I & reads e:LinkedList
            mList.add(runMethod);
            cList.add(new short[]{
                    0x0052, (short) (int) fix.fieldIdx.get(flDesc + "#currentAccount:I"),
                    0x0059, (short) (int) fix.fieldIdx.get(flDesc + "#s:I"),
                    0x006e, (short) (int) fix.methIdx.get(fuoDesc + "#c[]->V"), 0x0000,
                    0x0054, (short) (int) fix.fieldIdx.get(flDesc + "#f:Ljava/util/LinkedList;"),
                    0x0059, (short) (int) fix.fieldIdx.get(flDesc + "#r:I"),
                    0x0054, (short) (int) fix.fieldIdx.get(flDesc + "#e:Ljava/util/LinkedList;"),
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.FILE_LOADER, flDesc);

        BaseFragmentResolver.resolveBaseAndFragment(ctx, scanner, null);
        MediaResolver.resolveFileUploadOperation(ctx, scanner);

        assertEquals("o", ctx.methodMap.get("ApplicationLoader#isConnectionSlow"));
        assertEquals("a", ctx.methodMap.get("FileUploadOperation#calcTotalPartsCount"));
        assertEquals("b", ctx.methodMap.get("FileUploadOperation#cleanup"));
        assertEquals("c", ctx.methodMap.get("FileUploadOperation#start"));
        assertEquals("d", ctx.methodMap.get("FileUploadOperation#startUploadRequest"));

        assertEquals("h", ctx.fieldMap.get("FileUploadOperation#uploadChunkSize"));
        assertEquals("e", ctx.fieldMap.get("FileUploadOperation#maxRequestsCount"));
        assertEquals("f", ctx.fieldMap.get("FileUploadOperation#uploadConnectionsCount"));
        assertEquals("g", ctx.fieldMap.get("FileUploadOperation#uploadRequestsPerConnection"));
        assertEquals("n", ctx.fieldMap.get("FileUploadOperation#readBuffer"));
        assertEquals("j", ctx.fieldMap.get("FileUploadOperation#freeRequestIvs"));
        assertEquals("B", ctx.fieldMap.get("FileUploadOperation#isEncrypted"));
        assertEquals("i", ctx.fieldMap.get("FileUploadOperation#slowNetwork"));

        assertEquals("i0", ctx.methodMap.get("FileLoader#uploadFile"));
        assertEquals("K", ctx.fieldMap.get("FileLoader#fileLoaderQueue"));
        assertEquals("b", ctx.methodMap.get("FileLoader#postFileLoaderQueue"));
        assertEquals("f", ctx.fieldMap.get("FileLoader#uploadSmallOperationQueue"));
        assertEquals("s", ctx.fieldMap.get("FileLoader#currentUploadSmallOperationsCount"));
    }

    @Test
    public void resolvesSmallUploadQueueThroughD8LambdaDelegation() throws Exception {
        TinyDexFixture fix = new TinyDexFixture();

        String fuoDesc = "Lfuo/Op;";
        String flDesc = "Lfl/Loader;";
        String dqDesc = "Ldq/Queue;";
        String lambdaDesc = "Lfl/Loader$$ExternalSyntheticLambda1;";

        fix.addString("uploadinfo");
        fix.addString("_uploaded");
        fix.addString("_size");

        ClassSpec dq = fix.addClass(dqDesc, "Ljava/lang/Thread;", 0x0001);
        MethodSpec dqPost = new MethodSpec(dqDesc, "post", new ProtoSpec("Z", "Ljava/lang/Runnable;"), 0x0001, new short[]{0x0012, 0x000f}, 2, 2);
        dq.methods.add(dqPost);

        ClassSpec fuo = fix.addClass(fuoDesc, "Ljava/lang/Object;", 0x0001);
        MethodSpec fuoCleanup = new MethodSpec(fuoDesc, "cln", new ProtoSpec("V"), 0x0001, null, 2, 1);
        MethodSpec fuoStartOp = new MethodSpec(fuoDesc, "go", new ProtoSpec("V"), 0x0001, new short[]{0x000e}, 2, 1);
        fuo.methods.addAll(Arrays.asList(fuoCleanup, fuoStartOp));

        ClassSpec fl = fix.addClass(flDesc, "Ljava/lang/Object;", 0x0001);
        fl.fields.add(new FieldSpec(flDesc, "q", dqDesc, 0x0009));
        fl.fields.add(new FieldSpec(flDesc, "acct", "I", 0x0001));
        fl.fields.add(new FieldSpec(flDesc, "smallQ", "Ljava/util/LinkedList;", 0x0001));
        fl.fields.add(new FieldSpec(flDesc, "smallCnt", "I", 0x0001));
        MethodSpec flUpload = new MethodSpec(
                flDesc, "up", new ProtoSpec("V", "Ljava/lang/String;", "Z", "Z", "J", "I", "Z"), 0x0001, null, 8, 8);
        MethodSpec flStaticBridge = new MethodSpec(
                flDesc, "bridge", new ProtoSpec("V", flDesc, "Ljava/lang/String;"), 0x0009, null, 4, 2);
        MethodSpec flLambdaBody = new MethodSpec(
                flDesc, "lambda$up$0", new ProtoSpec("V", "Ljava/lang/String;"), 0x0002, null, 4, 2);
        fl.methods.addAll(Arrays.asList(flUpload, flStaticBridge, flLambdaBody));

        ClassSpec lambda = fix.addClass(lambdaDesc, "Ljava/lang/Object;", 0x1011);
        MethodSpec lInit = new MethodSpec(lambdaDesc, "<init>", new ProtoSpec("V"), 0x10001, new short[]{0x000e}, 2, 1);
        MethodSpec lRun = new MethodSpec(lambdaDesc, "run", new ProtoSpec("V"), 0x0011, null, 3, 1);
        lambda.methods.addAll(Arrays.asList(lInit, lRun));

        List<MethodSpec> mList = new ArrayList<>();
        List<short[]> cList = new ArrayList<>();
        fix.delayedCode.add(() -> {
            mList.add(dqPost);
            cList.add(dqPost.insns);

            mList.add(fuoCleanup);
            cList.add(new short[]{
                    0x001a, (short) (int) fix.strIdx.get("uploadinfo"),
                    0x001a, (short) (int) fix.strIdx.get("_uploaded"),
                    0x001a, (short) (int) fix.strIdx.get("_size"),
                    0x000e
            });
            mList.add(fuoStartOp);
            cList.add(fuoStartOp.insns);

            mList.add(flUpload);
            cList.add(new short[]{
                    0x0062, (short) (int) fix.fieldIdx.get(flDesc + "#q:" + dqDesc),
                    0x0070, (short) (int) fix.methIdx.get(lambdaDesc + "#<init>[]->V"), 0x0000,
                    0x006e, (short) (int) fix.methIdx.get(dqDesc + "#post[Ljava/lang/Runnable;]->Z"), 0x0000,
                    0x000e
            });

            mList.add(lInit);
            cList.add(lInit.insns);

            // 2-hop D8 bridge: Lambda.run -> static FileLoader.bridge -> private FileLoader.lambda$up$0
            mList.add(lRun);
            cList.add(new short[]{
                    0x0071, (short) (int) fix.methIdx.get(flDesc + "#bridge[" + flDesc + ", Ljava/lang/String;]->V"), 0x0000,
                    0x000e
            });

            mList.add(flStaticBridge);
            cList.add(new short[]{
                    0x0070, (short) (int) fix.methIdx.get(flDesc + "#lambda$up$0[Ljava/lang/String;]->V"), 0x0000,
                    0x000e
            });

            // FileLoader.lambda$up$0 accesses smallCnt, smallQ, and invokes fuo.go()
            mList.add(flLambdaBody);
            cList.add(new short[]{
                    0x0052, (short) (int) fix.fieldIdx.get(flDesc + "#acct:I"),
                    0x0059, (short) (int) fix.fieldIdx.get(flDesc + "#smallCnt:I"),
                    0x006e, (short) (int) fix.methIdx.get(fuoDesc + "#go[]->V"), 0x0000,
                    0x0054, (short) (int) fix.fieldIdx.get(flDesc + "#smallQ:Ljava/util/LinkedList;"),
                    0x000e
            });
        });

        DexScanner scanner = fix.buildAndOpen(mList, cList);
        MappingContext ctx = new MappingContext(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        ctx.addClass(ClassNames.FILE_LOADER, flDesc);

        MediaResolver.resolveFileUploadOperation(ctx, scanner);

        assertEquals("up", ctx.methodMap.get("FileLoader#uploadFile"));
        assertEquals("q", ctx.fieldMap.get("FileLoader#fileLoaderQueue"));
        assertEquals("post", ctx.methodMap.get("FileLoader#postFileLoaderQueue"));
        assertEquals("smallQ", ctx.fieldMap.get("FileLoader#uploadSmallOperationQueue"));
        assertEquals("smallCnt", ctx.fieldMap.get("FileLoader#currentUploadSmallOperationsCount"));
        assertEquals("go", ctx.methodMap.get("FileUploadOperation#start"));
        assertEquals("cln", ctx.methodMap.get("FileUploadOperation#cleanup"));
    }
}
