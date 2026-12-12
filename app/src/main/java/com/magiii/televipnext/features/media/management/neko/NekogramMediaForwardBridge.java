package com.magiii.televipnext.features.media.management.neko;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.media.management.MediaForwardRegistry;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

/** Handles Nekogram media batches without changing normal client forwarding. */
public final class NekogramMediaForwardBridge {
    private static final ThreadLocal<Boolean> SPLITTING = new ThreadLocal<>();
    private static final ThreadLocal<Integer> TOTAL = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> ALLOW_NATIVE = new ThreadLocal<>();

    private NekogramMediaForwardBridge() {}

    public static boolean intercept(
            BaseMethodHook.MethodHookParam param,
            Function<Object, Integer> accountResolver,
            BiPredicate<Object, Integer> isRestricted,
            Consumer<String> notify) {
        if (Boolean.TRUE.equals(SPLITTING.get()) || param.args == null
                || param.args.length < 6 || !(param.args[0] instanceof ArrayList)
                || !(param.args[1] instanceof Long)
                || !(param.args[2] instanceof Boolean)) return false;

        ArrayList<?> source = (ArrayList<?>) param.args[0];
        MediaForwardRegistry.Pending plan = MediaForwardRegistry.find(source);
        if (plan != null) {
            dispatch(param, plan, accountResolver, isRestricted, notify);
            return true;
        }
        if (!MediaForwardRegistry.conflictsWithRegisteredSelection(source)) return false;

        param.setResult(0);
        notify.accept(Translator.get(Keys.MediaForwardUnverified));
        Logger.w("MediaManagement: blocked altered >100-media handoff");
        return true;
    }

    public static int pickerCount(int defaultCount) {
        Integer total = TOTAL.get();
        return total != null && total > 0 ? total : defaultCount;
    }

    public static boolean pickerAllowsNative(boolean allowNative) {
        return allowNative || Boolean.TRUE.equals(ALLOW_NATIVE.get());
    }

    private static void dispatch(
            BaseMethodHook.MethodHookParam param,
            MediaForwardRegistry.Pending plan,
            Function<Object, Integer> accountResolver,
            BiPredicate<Object, Integer> isRestricted,
            Consumer<String> notify) {
        if (!(param.method instanceof Method)) {
            param.setResult(0);
            notify.accept(Translator.get(Keys.MediaForwardUnverified));
            return;
        }

        final Method nativeForward = (Method) param.method;
        final Object[] args = param.args.clone();
        int account = accountResolver.apply(param.thisObject);
        boolean anyNative = false;
        for (Object msg : plan.source) {
            if (!isRestricted.test(msg, account)) {
                anyNative = true;
                break;
            }
        }

        SPLITTING.set(Boolean.TRUE);
        TOTAL.set(plan.plan.mediaCount);
        ALLOW_NATIVE.set(anyNative);
        try {
            MediaForwardRegistry.submit(plan, batch -> {
                Object[] perBatch = args.clone();
                perBatch[0] = batch;
                nativeForward.setAccessible(true);
                Object nativeResult = nativeForward.invoke(param.thisObject, perBatch);
                if (nativeResult instanceof Integer
                        && ((Integer) nativeResult).intValue() != 0) {
                    throw new IllegalStateException("Native forward rejected batch");
                }
            });
        } catch (MediaForwardRegistry.DispatchInterrupted interrupted) {
            Logger.e(interrupted);
            // Never replay a submitted batch automatically.
            notify.accept(Translator.get(Keys.MediaForwardInterrupted));
            Logger.w("MediaManagement: partial enqueue; accepted chunks="
                    + interrupted.acceptedBatches + "/" + plan.batches.size());
        } catch (Throwable failure) {
            Logger.e(failure);
            notify.accept(Translator.get(Keys.MediaForwardInterrupted));
        } finally {
            SPLITTING.remove();
            TOTAL.remove();
            ALLOW_NATIVE.remove();
            param.setResult(0);
        }
    }
}
