package com.magiii.televipnext.telegram.obfuscate.auto;

import com.magiii.televipnext.core.logging.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class DexScanner {

    public static final class FieldInfo {
        public final boolean isStatic;
        public final String name;
        public final String typeDesc;
        public final String ownerDesc;

        public FieldInfo(boolean isStatic, String name, String typeDesc) {
            this(isStatic, name, typeDesc, null);
        }

        public FieldInfo(boolean isStatic, String name, String typeDesc, String ownerDesc) {
            this.isStatic = isStatic;
            this.name = name;
            this.typeDesc = typeDesc;
            this.ownerDesc = ownerDesc;
        }
    }

    public static final class MethodRef {
        public final String ownerDesc;
        public final String name;
        public final String[] paramDescs;
        public final String returnDesc;

        public MethodRef(String ownerDesc, String name, String[] paramDescs, String returnDesc) {
            this.ownerDesc = ownerDesc;
            this.name = name;
            this.paramDescs = paramDescs;
            this.returnDesc = returnDesc;
        }
    }

    public static final class TlSwitchInfo {
        public final String discriminatorField;
        public final Map<Integer, Integer> ctorToDisc;

        public TlSwitchInfo(String discriminatorField, Map<Integer, Integer> ctorToDisc) {
            this.discriminatorField = discriminatorField;
            this.ctorToDisc = ctorToDisc;
        }
    }

    public static boolean isLikelyTlConstructorConst(int c) {
        if (c >= -0xFFFF && c <= 0xFFFF) return false;
        int bits = Integer.bitCount(c);
        return bits > 1 && bits < 31;
    }

    public static final class MethodInfo {
        public final boolean isStatic;
        public final String name;
        public final String[] paramDescs;
        public final String returnDesc;
        public final int codeOff;
        public final DexPart dex;

        public MethodInfo(DexPart dex, boolean isStatic, String name, String[] paramDescs, String returnDesc, int codeOff) {
            this.dex = dex;
            this.isStatic = isStatic;
            this.name = name;
            this.paramDescs = paramDescs;
            this.returnDesc = returnDesc;
            this.codeOff = codeOff;
        }

        public int getInsnsSize() {
            return validInsnsSize(dex, codeOff);
        }

        public boolean readsFieldNamed(String fieldName) {
            if (fieldName == null) return false;
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return false;
            int insnsOff = codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = dex.buf.getShort(insnsOff + k * 2) & 0xFF;
                if (((op >= 0x52 && op <= 0x58) || (op >= 0x60 && op <= 0x66)) && k + 1 < insnsSize) {
                    int fIdx = dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < dex.fieldSz) {
                        int nIdx = dex.buf.getInt(dex.fieldOff + fIdx * 8 + 4);
                        if (fieldName.equals(dex.getString(nIdx))) return true;
                    }
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            return false;
        }

        public boolean checksInstanceOf(String typeDesc) {
            if (typeDesc == null) return false;
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return false;
            int insnsOff = codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = dex.buf.getShort(insnsOff + k * 2) & 0xFF;
                if (op == 0x20 && k + 1 < insnsSize) {
                    int tIdx = dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (typeDesc.equals(dex.getType(tIdx))) return true;
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            return false;
        }

        public boolean instantiatesClass(String typeDesc) {
            if (typeDesc == null) return false;
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return false;
            int insnsOff = codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = dex.buf.getShort(insnsOff + k * 2) & 0xFF;
                if (op == 0x22 && k + 1 < insnsSize) { // new-instance vAA, type@BBBB (21c)
                    int typeIdx = dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (typeDesc.equals(dex.getType(typeIdx))) return true;
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            return false;
        }

        public boolean containsConstInt(int target) {
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return false;
            int insnsOff = codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int unit = dex.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if (matchesConstIntAt(dex, insnsOff, k, insnsSize, unit, op, target)) {
                    return true;
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            return false;
        }

        public void forEachConstInt(IntConsumer consumer) {
            if (consumer == null) return;
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return;
            int insnsOff = codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int unit = dex.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if (op == 0x12) {
                    int val = (unit >> 12) & 0xF;
                    if (val >= 8) val -= 16;
                    consumer.accept(val);
                } else if (op == 0x13 && k + 1 < insnsSize) {
                    consumer.accept(dex.buf.getShort(insnsOff + (k + 1) * 2));
                } else if (op == 0x14 && k + 2 < insnsSize) {
                    consumer.accept(dex.buf.getInt(insnsOff + (k + 1) * 2));
                } else if (op == 0x15 && k + 1 < insnsSize) {
                    consumer.accept((dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF) << 16);
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
        }

        public boolean usesString(String target) {
            if (codeOff == 0 || target == null) return false;
            int idx = dex.findStringIndex(target);
            return idx >= 0 && dex.methodUsesString(codeOff, idx);
        }

        public boolean usesStringContaining(String needle) {
            if (codeOff == 0 || needle == null || needle.isEmpty()) return false;
            return dex.methodUsesStringContaining(codeOff, needle);
        }

        public int countDistinctTlConstructors() {
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return 0;
            int insnsOff = codeOff + 16;
            Set<Integer> ctors = new HashSet<>();
            int k = 0;
            while (k < insnsSize) {
                int unit = dex.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if (op == 0x14 && k + 2 < insnsSize) {
                    int val = dex.buf.getInt(insnsOff + (k + 1) * 2);
                    if (isLikelyTlConstructorConst(val)) ctors.add(val);
                } else if (op == 0x15 && k + 1 < insnsSize) {
                    int val = (dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF) << 16;
                    if (isLikelyTlConstructorConst(val)) ctors.add(val);
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            return ctors.size();
        }

        public TlSwitchInfo extractTlSwitchInfo() {
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0) return null;
            int insnsOff = codeOff + 16;
            Map<Integer, String> regToField = new HashMap<>();
            int k = 0;
            while (k < insnsSize) {
                int unit = dex.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if ((op == 0x52 || op == 0x56) && k + 1 < insnsSize) { // iget / iget-byte
                    int dstReg = (unit >> 8) & 0xF;
                    int fIdx = dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < dex.fieldSz) {
                        int nIdx = dex.buf.getInt(dex.fieldOff + fIdx * 8 + 4);
                        String fName = dex.getString(nIdx);
                        if (fName != null) regToField.put(dstReg, fName);
                    }
                } else if (op == 0x01) { // move vA, vB
                    String fName = regToField.get((unit >> 12) & 0xF);
                    int dst = (unit >> 8) & 0xF;
                    if (fName != null) regToField.put(dst, fName);
                    else regToField.remove(dst);
                } else if ((op >= 0x0a && op <= 0x0c) || (op >= 0x13 && op <= 0x19)) {
                    regToField.remove((unit >> 8) & 0xFF);
                } else if (op == 0x12 || (op >= 0x53 && op <= 0x58 && op != 0x56)) {
                    regToField.remove((unit >> 8) & 0xF);
                } else if (op == 0x2b && k + 2 < insnsSize) { // packed-switch
                    TlSwitchInfo info = parsePackedSwitch(dex, insnsOff, insnsSize, k, regToField.get((unit >> 8) & 0xFF));
                    if (info != null) return info;
                } else if (op == 0x2c && k + 2 < insnsSize) { // sparse-switch
                    TlSwitchInfo info = parseSparseSwitch(dex, insnsOff, insnsSize, k, regToField.get((unit >> 8) & 0xFF));
                    if (info != null) return info;
                } else if ((op == 0x38 || op == 0x39) && k + 1 < insnsSize) { // if-eqz / if-nez
                    TlSwitchInfo info = parseBinaryBranch(dex, insnsOff, insnsSize, k, op, regToField.get((unit >> 8) & 0xFF));
                    if (info != null) return info;
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            return null;
        }

        /**
         * Locates the first {@code const-string} loading {@code target} in this method and,
         * if enclosed in an R8-merged {@code packed-switch}, {@code sparse-switch}, or
         * {@code if-eqz}/{@code if-nez} on an instance {@code int}/{@code byte} discriminator field,
         * returns {@code "<fieldName>:<caseKey>"}. Returns {@code ""} if the string is present
         * without a discriminator switch, or {@code null} if the string is absent.
         */
        public String findSwitchCaseForString(String target) {
            int insnsSize = validInsnsSize(dex, codeOff);
            if (insnsSize == 0 || target == null) return null;
            int targetStrIdx = dex.findStringIndex(target);
            if (targetStrIdx < 0) return null;
            int insnsOff = codeOff + 16;

            int strPos = -1;
            int k = 0;
            while (k < insnsSize) {
                int unit = dex.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if (op == 0x1a && k + 1 < insnsSize) {
                    int sIdx = dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (sIdx == targetStrIdx) {
                        strPos = k;
                        break;
                    }
                } else if (op == 0x1b && k + 2 < insnsSize) {
                    int sIdx = dex.buf.getInt(insnsOff + (k + 1) * 2);
                    if (sIdx == targetStrIdx) {
                        strPos = k;
                        break;
                    }
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            if (strPos < 0) return null;

            Map<Integer, String> regToField = new HashMap<>();
            int bestSwitchStart = -1;
            String bestSwitchResult = null;
            int bestBranchStart = -1;
            String bestBranchResult = null;
            k = 0;
            while (k < strPos) {
                int unit = dex.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if ((op == 0x52 || op == 0x56) && k + 1 < insnsSize) { // iget / iget-byte
                    int dstReg = (unit >> 8) & 0xF;
                    int fIdx = dex.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < dex.fieldSz) {
                        int nIdx = dex.buf.getInt(dex.fieldOff + fIdx * 8 + 4);
                        String fName = dex.getString(nIdx);
                        if (fName != null) regToField.put(dstReg, fName);
                    }
                } else if (op == 0x01) {
                    String fName = regToField.get((unit >> 12) & 0xF);
                    int dst = (unit >> 8) & 0xF;
                    if (fName != null) regToField.put(dst, fName);
                    else regToField.remove(dst);
                } else if ((op >= 0x0a && op <= 0x0c)
                        || (op >= 0x13 && op <= 0x1b)
                        || op == 0x22
                        || (op >= 0x44 && op <= 0x4a)
                        || (op >= 0x60 && op <= 0x66)) {
                    regToField.remove((unit >> 8) & 0xFF);
                } else if (op == 0x12 || (op >= 0x53 && op <= 0x58 && op != 0x56)) {
                    regToField.remove((unit >> 8) & 0xF);
                } else if (op == 0x2b && k + 2 < insnsSize) { // packed-switch
                    String disc = regToField.get((unit >> 8) & 0xFF);
                    if (disc != null) {
                        int[] match = matchPackedSwitchCaseForPos(dex, insnsOff, insnsSize, k, strPos);
                        if (match != null && match[0] >= bestSwitchStart) {
                            bestSwitchStart = match[0];
                            bestSwitchResult = disc + ":" + match[1];
                        }
                    }
                } else if (op == 0x2c && k + 2 < insnsSize) { // sparse-switch
                    String disc = regToField.get((unit >> 8) & 0xFF);
                    if (disc != null) {
                        int[] match = matchSparseSwitchCaseForPos(dex, insnsOff, insnsSize, k, strPos);
                        if (match != null && match[0] >= bestSwitchStart) {
                            bestSwitchStart = match[0];
                            bestSwitchResult = disc + ":" + match[1];
                        }
                    }
                } else if ((op == 0x38 || op == 0x39) && k + 1 < insnsSize) { // if-eqz / if-nez
                    String disc = regToField.get((unit >> 8) & 0xFF);
                    if (disc != null) {
                        int branchTarget = resolveGotoStart(dex, insnsOff, insnsSize, k + dex.buf.getShort(insnsOff + (k + 1) * 2));
                        if (branchTarget > strPos) {
                            int start = k + 2;
                            int key = (op == 0x38) ? 1 : 0;
                            if (start >= bestBranchStart) {
                                bestBranchStart = start;
                                bestBranchResult = disc + ":" + key;
                            }
                        } else if (branchTarget == strPos) {
                            int key = (op == 0x38) ? 0 : 1;
                            if (branchTarget >= bestBranchStart) {
                                bestBranchStart = branchTarget;
                                bestBranchResult = disc + ":" + key;
                            }
                        }
                    }
                }
                k += insnWidth(dex.buf, insnsOff, k, insnsSize);
            }
            if (bestSwitchResult != null) return bestSwitchResult;
            if (bestBranchResult != null) return bestBranchResult;
            return "";
        }
    }

    private static int resolveGotoStart(DexPart dex, int insnsOff, int insnsSize, int pos) {
        int cur = pos;
        for (int hop = 0; hop < 3 && cur >= 0 && cur < insnsSize; hop++) {
            int unit = dex.buf.getShort(insnsOff + cur * 2) & 0xFFFF;
            int op = unit & 0xFF;
            if (op == 0x28) {
                int off = (byte) (unit >> 8);
                if (off == 0) break;
                cur += off;
            } else if (op == 0x29 && cur + 1 < insnsSize) {
                int off = dex.buf.getShort(insnsOff + (cur + 1) * 2);
                if (off == 0) break;
                cur += off;
            } else if (op == 0x2a && cur + 2 < insnsSize) {
                int off = dex.buf.getInt(insnsOff + (cur + 1) * 2);
                if (off == 0) break;
                cur += off;
            } else {
                break;
            }
        }
        return cur;
    }

    private static int[] matchPackedSwitchCaseForPos(
            DexPart dex, int insnsOff, int insnsSize, int switchPos, int targetStrPos) {
        int payPos = switchPos + dex.buf.getInt(insnsOff + (switchPos + 1) * 2);
        if (payPos < 0 || payPos + 3 >= insnsSize
                || (dex.buf.getShort(insnsOff + payPos * 2) & 0xFFFF) != 0x0100) {
            return null;
        }
        int size = dex.buf.getShort(insnsOff + (payPos + 1) * 2) & 0xFFFF;
        int firstKey = dex.buf.getInt(insnsOff + (payPos + 2) * 2);
        int bestStart = -1;
        Integer bestKey = null;
        for (int i = 0; i < size && payPos + 4 + i * 2 + 1 < insnsSize; i++) {
            int rawTarget = switchPos + dex.buf.getInt(insnsOff + (payPos + 4 + i * 2) * 2);
            int start = resolveGotoStart(dex, insnsOff, insnsSize, rawTarget);
            if (start <= targetStrPos && start > bestStart) {
                bestStart = start;
                bestKey = firstKey + i;
            }
        }
        if (firstKey == 0 && switchPos + 3 < insnsSize) {
            int ftUnit = dex.buf.getShort(insnsOff + (switchPos + 3) * 2) & 0xFFFF;
            int ftOp = ftUnit & 0xFF;
            if (ftOp != 0x0e && ftOp != 0x0f && ftOp != 0x10 && ftOp != 0x11 && ftOp != 0x27) {
                int ftStart = resolveGotoStart(dex, insnsOff, insnsSize, switchPos + 3);
                if (ftStart <= targetStrPos && ftStart > bestStart) {
                    bestStart = ftStart;
                    bestKey = size;
                }
            }
        }
        return bestKey != null ? new int[]{bestStart, bestKey} : null;
    }

    private static int[] matchSparseSwitchCaseForPos(
            DexPart dex, int insnsOff, int insnsSize, int switchPos, int targetStrPos) {
        int payPos = switchPos + dex.buf.getInt(insnsOff + (switchPos + 1) * 2);
        if (payPos < 0 || payPos + 1 >= insnsSize
                || (dex.buf.getShort(insnsOff + payPos * 2) & 0xFFFF) != 0x0200) {
            return null;
        }
        int size = dex.buf.getShort(insnsOff + (payPos + 1) * 2) & 0xFFFF;
        int bestStart = -1;
        Integer bestKey = null;
        for (int i = 0; i < size && payPos + 2 + size * 2 + i * 2 + 1 < insnsSize; i++) {
            int key = dex.buf.getInt(insnsOff + (payPos + 2 + i * 2) * 2);
            int rawTarget = switchPos + dex.buf.getInt(insnsOff + (payPos + 2 + size * 2 + i * 2) * 2);
            int start = resolveGotoStart(dex, insnsOff, insnsSize, rawTarget);
            if (start <= targetStrPos && start > bestStart) {
                bestStart = start;
                bestKey = key;
            }
        }
        return bestKey != null ? new int[]{bestStart, bestKey} : null;
    }

    private static TlSwitchInfo parsePackedSwitch(
            DexPart dex, int insnsOff, int insnsSize, int switchPos, String discField) {
        if (discField == null) return null;
        int payPos = switchPos + dex.buf.getInt(insnsOff + (switchPos + 1) * 2);
        if (payPos < 0 || payPos + 3 >= insnsSize
                || (dex.buf.getShort(insnsOff + payPos * 2) & 0xFFFF) != 0x0100) {
            return null;
        }
        int size = dex.buf.getShort(insnsOff + (payPos + 1) * 2) & 0xFFFF;
        int firstKey = dex.buf.getInt(insnsOff + (payPos + 2) * 2);
        Map<Integer, Integer> map = new HashMap<>();
        for (int i = 0; i < size && payPos + 4 + i * 2 + 1 < insnsSize; i++) {
            int targetPos = switchPos + dex.buf.getInt(insnsOff + (payPos + 4 + i * 2) * 2);
            Integer ctor = findFirstTlCtorFrom(dex, insnsOff, insnsSize, targetPos);
            if (ctor != null) map.put(ctor, firstKey + i);
        }
        if (firstKey == 0) {
            Integer defCtor = findFirstTlCtorFrom(dex, insnsOff, insnsSize, switchPos + 3);
            if (defCtor != null && !map.containsKey(defCtor)) map.put(defCtor, size);
        }
        return map.isEmpty() ? null : new TlSwitchInfo(discField, map);
    }

    private static TlSwitchInfo parseSparseSwitch(
            DexPart dex, int insnsOff, int insnsSize, int switchPos, String discField) {
        if (discField == null) return null;
        int payPos = switchPos + dex.buf.getInt(insnsOff + (switchPos + 1) * 2);
        if (payPos < 0 || payPos + 1 >= insnsSize
                || (dex.buf.getShort(insnsOff + payPos * 2) & 0xFFFF) != 0x0200) {
            return null;
        }
        int size = dex.buf.getShort(insnsOff + (payPos + 1) * 2) & 0xFFFF;
        Map<Integer, Integer> map = new HashMap<>();
        for (int i = 0; i < size && payPos + 2 + size * 2 + i * 2 + 1 < insnsSize; i++) {
            int key = dex.buf.getInt(insnsOff + (payPos + 2 + i * 2) * 2);
            int targetPos = switchPos + dex.buf.getInt(insnsOff + (payPos + 2 + size * 2 + i * 2) * 2);
            Integer ctor = findFirstTlCtorFrom(dex, insnsOff, insnsSize, targetPos);
            if (ctor != null) map.put(ctor, key);
        }
        return map.isEmpty() ? null : new TlSwitchInfo(discField, map);
    }

    private static TlSwitchInfo parseBinaryBranch(
            DexPart dex, int insnsOff, int insnsSize, int branchPos, int op, String discField) {
        if (discField == null) return null;
        int branchTarget = branchPos + dex.buf.getShort(insnsOff + (branchPos + 1) * 2);
        int fallthrough = branchPos + 2;
        int zeroTarget = (op == 0x38) ? branchTarget : fallthrough;
        int nonZeroTarget = (op == 0x38) ? fallthrough : branchTarget;
        Integer zeroCtor = findFirstTlCtorFrom(dex, insnsOff, insnsSize, zeroTarget);
        Integer nonZeroCtor = findFirstTlCtorFrom(dex, insnsOff, insnsSize, nonZeroTarget);
        if (zeroCtor == null || nonZeroCtor == null || zeroCtor.equals(nonZeroCtor)) return null;
        Map<Integer, Integer> map = new HashMap<>();
        map.put(zeroCtor, 0);
        map.put(nonZeroCtor, 1);
        return new TlSwitchInfo(discField, map);
    }

    private static Integer findFirstTlCtorFrom(DexPart dex, int insnsOff, int insnsSize, int startPos) {
        int pos = startPos;
        Set<Integer> visited = new HashSet<>();
        for (int step = 0; step < 12 && pos >= 0 && pos < insnsSize; step++) {
            if (!visited.add(pos)) break;
            int unit = dex.buf.getShort(insnsOff + pos * 2) & 0xFFFF;
            int op = unit & 0xFF;
            if (op == 0x14 && pos + 2 < insnsSize) {
                int val = dex.buf.getInt(insnsOff + (pos + 1) * 2);
                if (isLikelyTlConstructorConst(val)) return val;
            } else if (op == 0x15 && pos + 1 < insnsSize) {
                int val = (dex.buf.getShort(insnsOff + (pos + 1) * 2) & 0xFFFF) << 16;
                if (isLikelyTlConstructorConst(val)) return val;
            } else if (op == 0x28) {
                int off = (byte) (unit >> 8);
                if (off == 0) break;
                pos += off;
                continue;
            } else if (op == 0x29 && pos + 1 < insnsSize) {
                int off = dex.buf.getShort(insnsOff + (pos + 1) * 2);
                if (off == 0) break;
                pos += off;
                continue;
            } else if (op == 0x2a && pos + 2 < insnsSize) {
                int off = dex.buf.getInt(insnsOff + (pos + 1) * 2);
                if (off == 0) break;
                pos += off;
                continue;
            } else if (op == 0x0e || op == 0x0f || op == 0x10 || op == 0x11 || op == 0x27) {
                break;
            }
            pos += insnWidth(dex.buf, insnsOff, pos, insnsSize);
        }
        return null;
    }

    public static final class DexPart {
        final byte[] data;
        public final ByteBuffer buf;
        final int strSz, strOff;
        final int typeSz, typeOff;
        final int protoSz, protoOff;
        public final int fieldSz, fieldOff;
        public final int methSz, methOff;
        final int clsSz, clsOff;
        final String[] strCache;
        final Map<String, Integer> strIndexCache = new HashMap<>();
        final String[] typeCache;
        final String[] protoRetCache;
        final String[][] protoParamsCache;
        final String[] clsDescs;
        final int[] priorityClsIdxs;
        final int[] sdkClsIdxs;
        final Object[] fieldsCache;
        final Object[] methodsCache;

        DexPart(byte[] data) {
            if (data == null || data.length < 112) {
                throw new IllegalArgumentException("Invalid DEX header length");
            }
            if (data[0] != 'd' || data[1] != 'e' || data[2] != 'x' || data[3] != '\n') {
                throw new IllegalArgumentException("Invalid DEX magic");
            }
            this.data = data;
            this.buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            int endian = buf.getInt(40);
            if (endian != 0x12345678) {
                throw new IllegalArgumentException("Unsupported DEX endianness: 0x" + Integer.toHexString(endian));
            }
            this.strSz = buf.getInt(56);
            this.strOff = buf.getInt(60);
            this.typeSz = buf.getInt(64);
            this.typeOff = buf.getInt(68);
            this.protoSz = buf.getInt(72);
            this.protoOff = buf.getInt(76);
            this.fieldSz = buf.getInt(80);
            this.fieldOff = buf.getInt(84);
            this.methSz = buf.getInt(88);
            this.methOff = buf.getInt(92);
            this.clsSz = buf.getInt(96);
            this.clsOff = buf.getInt(100);
            validateTableRange(data.length, strOff, strSz, 4L, "string_ids");
            validateTableRange(data.length, typeOff, typeSz, 4L, "type_ids");
            validateTableRange(data.length, protoOff, protoSz, 12L, "proto_ids");
            validateTableRange(data.length, fieldOff, fieldSz, 8L, "field_ids");
            validateTableRange(data.length, methOff, methSz, 8L, "method_ids");
            validateTableRange(data.length, clsOff, clsSz, 32L, "class_defs");

            this.strCache = new String[strSz];
            this.typeCache = new String[typeSz];
            this.protoRetCache = new String[protoSz];
            this.protoParamsCache = new String[protoSz][];
            this.clsDescs = new String[clsSz];
            this.fieldsCache = new Object[clsSz];
            this.methodsCache = new Object[clsSz];

            int[] tmpPriority = new int[clsSz];
            int[] tmpSdk = new int[clsSz];
            int pCount = 0;
            int sCount = 0;
            for (int i = 0; i < clsSz; i++) {
                int cIdx = buf.getInt(clsOff + i * 32);
                String desc = getType(cIdx);
                clsDescs[i] = desc;
                if (isThirdPartySdkDesc(desc)) {
                    tmpSdk[sCount++] = i;
                } else {
                    tmpPriority[pCount++] = i;
                }
            }
            this.priorityClsIdxs = Arrays.copyOf(tmpPriority, pCount);
            this.sdkClsIdxs = Arrays.copyOf(tmpSdk, sCount);
        }

        private static void validateTableRange(int len, int off, int sz, long entryBytes, String name) {
            if (sz < 0) {
                throw new IllegalArgumentException("Negative DEX " + name + " size: " + sz);
            }
            if (sz > 0 && (off < 0 || (long) off + (long) sz * entryBytes > len)) {
                throw new IllegalArgumentException("Out-of-bounds DEX " + name + " table");
            }
        }

        public String getString(int idx) {
            if (idx < 0 || idx >= strSz) return null;
            String cached = strCache[idx];
            if (cached != null) return cached;
            int off = buf.getInt(strOff + idx * 4);
            if (off < 0 || off >= data.length) return null;
            int[] pos = new int[]{off};
            int utf16Len = readUleb128(data, pos);
            int start = pos[0];
            String s = decodeMutf8(data, start, utf16Len);
            strCache[idx] = s;
            return s;
        }

        private static String decodeMutf8(byte[] data, int start, int utf16Len) {
            char[] out = new char[Math.max(utf16Len, 0)];
            int s = 0;
            int p = start;
            while (p < data.length) {
                int a = data[p++] & 0xFF;
                if (a == 0) break;
                if (s >= out.length) {
                    char[] grown = new char[out.length + 16];
                    System.arraycopy(out, 0, grown, 0, out.length);
                    out = grown;
                }
                if (a < 0x80) {
                    out[s++] = (char) a;
                } else if ((a & 0xE0) == 0xC0) {
                    if (p >= data.length) break;
                    int b = data[p++] & 0xFF;
                    out[s++] = (char) (((a & 0x1F) << 6) | (b & 0x3F));
                } else if ((a & 0xF0) == 0xE0) {
                    if (p + 1 >= data.length) break;
                    int b = data[p++] & 0xFF;
                    int c = data[p++] & 0xFF;
                    out[s++] = (char) (((a & 0x0F) << 12) | ((b & 0x3F) << 6) | (c & 0x3F));
                } else {
                    out[s++] = '\uFFFD';
                }
            }
            return new String(out, 0, s);
        }

        public String getType(int idx) {
            if (idx < 0 || idx >= typeSz) return null;
            String cached = typeCache[idx];
            if (cached != null) return cached;
            String t = getString(buf.getInt(typeOff + idx * 4));
            typeCache[idx] = t;
            return t;
        }

        String getSuper(int clsDefIdx) {
            int supIdx = buf.getInt(clsOff + clsDefIdx * 32 + 8);
            if (supIdx == -1) return null;
            return getType(supIdx);
        }

        List<String> getInterfaces(int clsDefIdx) {
            int ifOff = buf.getInt(clsOff + clsDefIdx * 32 + 12);
            if (ifOff <= 0 || ifOff + 4 > buf.capacity()) return Collections.emptyList();
            int count = buf.getInt(ifOff);
            if (count <= 0 || ifOff + 4 + count * 2 > buf.capacity()) return Collections.emptyList();
            List<String> out = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String t = getType(buf.getShort(ifOff + 4 + i * 2) & 0xFFFF);
                if (t != null) out.add(t);
            }
            return out;
        }

        public int findStringIndex(String target) {
            if (target == null) return -1;
            Integer cached = strIndexCache.get(target);
            if (cached != null) return cached;
            int lo = 0, hi = strSz - 1;
            int result = -1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                String s = getString(mid);
                if (s == null) break;
                int cmp = s.compareTo(target);
                if (cmp == 0) {
                    result = mid;
                    break;
                }
                if (cmp < 0) lo = mid + 1;
                else hi = mid - 1;
            }
            strIndexCache.put(target, result);
            return result;
        }

        boolean methodUsesString(int codeOff, int strIdx) {
            if (strIdx < 0) return false;
            int insnsSize = validInsnsSize(this, codeOff);
            if (insnsSize == 0) return false;
            int insnsOff = codeOff + 16;
            int i = 0;
            while (i < insnsSize) {
                int op = buf.getShort(insnsOff + i * 2) & 0xFF;
                if (readConstStringIdx(this, insnsOff, i, insnsSize, op) == strIdx) {
                    return true;
                }
                i += insnWidth(buf, insnsOff, i, insnsSize);
            }
            return false;
        }

        boolean methodUsesStringContaining(int codeOff, String needle) {
            int insnsSize = validInsnsSize(this, codeOff);
            if (insnsSize == 0) return false;
            int insnsOff = codeOff + 16;
            int i = 0;
            while (i < insnsSize) {
                int op = buf.getShort(insnsOff + i * 2) & 0xFF;
                int idx = readConstStringIdx(this, insnsOff, i, insnsSize, op);
                if (idx >= 0) {
                    String s = getString(idx);
                    if (s != null && s.contains(needle)) {
                        return true;
                    }
                }
                i += insnWidth(buf, insnsOff, i, insnsSize);
            }
            return false;
        }

        boolean classUsesAllStrings(int clsDefIdx, int[] strIndices) {
            int classDataOff = buf.getInt(clsOff + clsDefIdx * 32 + 24);
            if (classDataOff <= 0 || classDataOff >= data.length) return false;
            int[] pos = new int[]{classDataOff};
            int sf = readUleb128(data, pos);
            int inf = readUleb128(data, pos);
            int dm = readUleb128(data, pos);
            int vm = readUleb128(data, pos);
            for (int i = 0; i < sf + inf; i++) {
                readUleb128(data, pos);
                readUleb128(data, pos);
            }
            boolean[] found = new boolean[strIndices.length];
            int remaining = strIndices.length;
            for (int i = 0; i < dm + vm; i++) {
                readUleb128(data, pos);
                readUleb128(data, pos);
                int codeOff = readUleb128(data, pos);
                int insnsSize = validInsnsSize(this, codeOff);
                if (insnsSize > 0) {
                    int insnsOff = codeOff + 16;
                    int k = 0;
                    while (k < insnsSize) {
                        int op = buf.getShort(insnsOff + k * 2) & 0xFF;
                        int idx = readConstStringIdx(this, insnsOff, k, insnsSize, op);
                        if (idx >= 0) {
                            for (int s = 0; s < strIndices.length; s++) {
                                if (!found[s] && idx == strIndices[s]) {
                                    found[s] = true;
                                    if (--remaining == 0) return true;
                                }
                            }
                        }
                        k += insnWidth(buf, insnsOff, k, insnsSize);
                    }
                }
            }
            return false;
        }

        @SuppressWarnings("unchecked")
        List<FieldInfo> getFields(int clsDefIdx) {
            if (clsDefIdx < 0 || clsDefIdx >= fieldsCache.length) return Collections.emptyList();
            Object cached = fieldsCache[clsDefIdx];
            if (cached != null) return (List<FieldInfo>) cached;
            int classDataOff = buf.getInt(clsOff + clsDefIdx * 32 + 24);
            if (classDataOff <= 0 || classDataOff >= data.length) {
                fieldsCache[clsDefIdx] = Collections.emptyList();
                return Collections.emptyList();
            }
            List<FieldInfo> out = new ArrayList<>();
            String ownerDesc = clsDescs[clsDefIdx];
            int[] pos = new int[]{classDataOff};
            int sf = readUleb128(data, pos);
            int inf = readUleb128(data, pos);
            readUleb128(data, pos);
            readUleb128(data, pos);

            int idx = 0;
            for (int i = 0; i < sf; i++) {
                idx += readUleb128(data, pos);
                readUleb128(data, pos);
                if (idx < 0 || idx >= fieldSz) break;
                int tIdx = buf.getShort(fieldOff + idx * 8 + 2) & 0xFFFF;
                int nIdx = buf.getInt(fieldOff + idx * 8 + 4);
                out.add(new FieldInfo(true, getString(nIdx), getType(tIdx), ownerDesc));
            }
            idx = 0;
            for (int i = 0; i < inf; i++) {
                idx += readUleb128(data, pos);
                readUleb128(data, pos);
                if (idx < 0 || idx >= fieldSz) break;
                int tIdx = buf.getShort(fieldOff + idx * 8 + 2) & 0xFFFF;
                int nIdx = buf.getInt(fieldOff + idx * 8 + 4);
                out.add(new FieldInfo(false, getString(nIdx), getType(tIdx), ownerDesc));
            }
            List<FieldInfo> immutable = Collections.unmodifiableList(out);
            fieldsCache[clsDefIdx] = immutable;
            return immutable;
        }

        @SuppressWarnings("unchecked")
        List<MethodInfo> getMethods(int clsDefIdx) {
            if (clsDefIdx < 0 || clsDefIdx >= methodsCache.length) return Collections.emptyList();
            Object cached = methodsCache[clsDefIdx];
            if (cached != null) return (List<MethodInfo>) cached;
            int classDataOff = buf.getInt(clsOff + clsDefIdx * 32 + 24);
            if (classDataOff <= 0 || classDataOff >= data.length) {
                methodsCache[clsDefIdx] = Collections.emptyList();
                return Collections.emptyList();
            }
            List<MethodInfo> out = new ArrayList<>();
            int[] pos = new int[]{classDataOff};
            int sf = readUleb128(data, pos);
            int inf = readUleb128(data, pos);
            int dm = readUleb128(data, pos);
            int vm = readUleb128(data, pos);
            for (int i = 0; i < sf + inf; i++) {
                readUleb128(data, pos);
                readUleb128(data, pos);
            }
            for (int g = 0; g < 2; g++) {
                int cnt = (g == 0) ? dm : vm;
                int idx = 0;
                for (int i = 0; i < cnt; i++) {
                    idx += readUleb128(data, pos);
                    int acc = readUleb128(data, pos);
                    int codeOff = readUleb128(data, pos);
                    if (idx < 0 || idx >= methSz) break;
                    boolean isStatic = (acc & 0x0008) != 0;
                    int pIdx = buf.getShort(methOff + idx * 8 + 2) & 0xFFFF;
                    int nIdx = buf.getInt(methOff + idx * 8 + 4);
                    out.add(new MethodInfo(this, isStatic, getString(nIdx), getProtoParams(pIdx), getProtoReturn(pIdx), codeOff));
                }
            }
            List<MethodInfo> immutable = Collections.unmodifiableList(out);
            methodsCache[clsDefIdx] = immutable;
            return immutable;
        }

        private static final String[] EMPTY_STRINGS = new String[0];

        public String getProtoReturn(int pIdx) {
            if (pIdx < 0 || pIdx >= protoSz) return null;
            String cached = protoRetCache[pIdx];
            if (cached != null) return cached;
            String ret = getType(buf.getInt(protoOff + pIdx * 12 + 4));
            protoRetCache[pIdx] = ret;
            return ret;
        }

        public String[] getProtoParams(int pIdx) {
            if (pIdx < 0 || pIdx >= protoSz) return EMPTY_STRINGS;
            String[] cached = protoParamsCache[pIdx];
            if (cached != null) return cached;
            int paramsOff = buf.getInt(protoOff + pIdx * 12 + 8);
            if (paramsOff <= 0 || paramsOff + 4 > data.length) {
                protoParamsCache[pIdx] = EMPTY_STRINGS;
                return EMPTY_STRINGS;
            }
            int pCnt = buf.getInt(paramsOff);
            if (pCnt < 0 || (long) paramsOff + 4L + (long) pCnt * 2L > data.length) {
                protoParamsCache[pIdx] = EMPTY_STRINGS;
                return EMPTY_STRINGS;
            }
            String[] params = new String[pCnt];
            for (int k = 0; k < pCnt; k++) {
                params[k] = getType(buf.getShort(paramsOff + 4 + k * 2) & 0xFFFF);
            }
            protoParamsCache[pIdx] = params;
            return params;
        }
    }

    static boolean isThirdPartySdkDesc(String desc) {
        if (desc == null || desc.length() < 4 || desc.charAt(0) != 'L') return false;
        char c1 = desc.charAt(1);
        switch (c1) {
            case 'a':
                return desc.startsWith("Landroidx/") || desc.startsWith("Landroid/");
            case 'c':
                return desc.startsWith("Lcom/google/")
                        || desc.startsWith("Lcom/android/")
                        || desc.startsWith("Lcom/fasterxml/")
                        || desc.startsWith("Lcom/squareup/")
                        || desc.startsWith("Lcom/facebook/")
                        || desc.startsWith("Lcom/applovin/")
                        || desc.startsWith("Lcom/bytedance/")
                        || desc.startsWith("Lcom/unity3d/")
                        || desc.startsWith("Lcom/ironsource/")
                        || desc.startsWith("Lcom/mbridge/")
                        || desc.startsWith("Lcom/vungle/")
                        || desc.startsWith("Lcom/yandex/")
                        || desc.startsWith("Lcom/huawei/")
                        || desc.startsWith("Lcom/samsung/")
                        || desc.startsWith("Lcom/binance/")
                        || desc.startsWith("Lcom/walletconnect/")
                        || desc.startsWith("Lcom/trustwallet/")
                        || desc.startsWith("Lcom/appsflyer/")
                        || desc.startsWith("Lcom/adjust/")
                        || desc.startsWith("Lcom/airbnb/")
                        || desc.startsWith("Lcom/bumptech/")
                        || desc.startsWith("Lcom/amazon/")
                        || desc.startsWith("Lcom/microsoft/")
                        || desc.startsWith("Lcom/stripe/")
                        || desc.startsWith("Lcom/sumsub/")
                        || desc.startsWith("Lcom/mixpanel/")
                        || desc.startsWith("Lcom/amplitude/");
            case 'd':
                return desc.startsWith("Ldalvik/");
            case 'i':
                return desc.startsWith("Lio/reactivex/")
                        || desc.startsWith("Lio/ktor/")
                        || desc.startsWith("Lio/sentry/")
                        || desc.startsWith("Lio/netty/")
                        || desc.startsWith("Lio/grpc/")
                        || desc.startsWith("Lio/realm/")
                        || desc.startsWith("Lio/insert/");
            case 'j':
                return desc.startsWith("Ljava/")
                        || desc.startsWith("Ljavax/")
                        || desc.startsWith("Lj$/");
            case 'k':
                return desc.startsWith("Lkotlin/") || desc.startsWith("Lkotlinx/");
            case 'o':
                return desc.startsWith("Lokhttp3/")
                        || desc.startsWith("Lokio/")
                        || desc.startsWith("Lorg/bouncycastle/")
                        || desc.startsWith("Lorg/spongycastle/")
                        || desc.startsWith("Lorg/web3j/")
                        || desc.startsWith("Lorg/apache/")
                        || desc.startsWith("Lorg/webrtc/")
                        || desc.startsWith("Lorg/koin/")
                        || desc.startsWith("Lorg/slf4j/")
                        || desc.startsWith("Lorg/json/")
                        || desc.startsWith("Lorg/ton/")
                        || desc.startsWith("Lorg/jetbrains/")
                        || desc.startsWith("Lorg/intellij/")
                        || desc.startsWith("Lorg/jsoup/")
                        || desc.startsWith("Lorg/chromium/");
            case 'r':
                return desc.startsWith("Lretrofit2/");
            case 's':
                return desc.startsWith("Lsun/");
            default:
                return false;
        }
    }

    private static final class PackedList {
        int[] partIdxs = new int[4];
        int[] clsIdxs = new int[4];
        int size = 0;

        void add(int partIdx, int clsIdx) {
            if (size == partIdxs.length) {
                int next = partIdxs.length << 1;
                partIdxs = Arrays.copyOf(partIdxs, next);
                clsIdxs = Arrays.copyOf(clsIdxs, next);
            }
            partIdxs[size] = partIdx;
            clsIdxs[size] = clsIdx;
            size++;
        }
    }

    private final List<DexPart> parts = new ArrayList<>();
    private final Map<String, Long> classIndex = new HashMap<>();
    private final Map<String, PackedList> superPriorityIndex = new HashMap<>();
    private final Map<String, PackedList> superSdkIndex = new HashMap<>();

    public DexScanner(String apkPath) throws Exception {
        this(new String[]{apkPath});
    }

    public DexScanner(String... apkPaths) throws Exception {
        if (apkPaths == null) return;
        Set<String> uniquePaths = new LinkedHashSet<>();
        for (String path : apkPaths) {
            if (path != null && !path.isEmpty()) {
                uniquePaths.add(path);
            }
        }
        for (String path : uniquePaths) {
            try (ZipFile zf = new ZipFile(path)) {
                Enumeration<? extends ZipEntry> entries = zf.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    String name = e.getName();
                    if (name.startsWith("classes") && name.endsWith(".dex") && !name.contains("/")) {
                        try (InputStream is = zf.getInputStream(e)) {
                            parts.add(new DexPart(readEntryBytes(is, e.getSize())));
                        } catch (IllegalArgumentException badDex) {
                            Logger.w("DexScanner: skipping malformed " + name + " in " + path + ": " + badDex.getMessage());
                        }
                    }
                }
            }
        }
        for (int p = 0; p < parts.size(); p++) {
            DexPart part = parts.get(p);
            for (int cidx : part.priorityClsIdxs) {
                indexClassEntry(p, part, cidx, true);
            }
            for (int cidx : part.sdkClsIdxs) {
                indexClassEntry(p, part, cidx, false);
            }
        }
    }

    private void indexClassEntry(int partIdx, DexPart part, int cidx, boolean priority) {
        String desc = part.clsDescs[cidx];
        if (desc == null) return;
        long packed = (((long) partIdx) << 32) | (cidx & 0xFFFFFFFFL);
        classIndex.putIfAbsent(desc, packed);
        String sup = part.getSuper(cidx);
        if (sup != null) {
            Map<String, PackedList> target = priority ? superPriorityIndex : superSdkIndex;
            PackedList list = target.get(sup);
            if (list == null) {
                list = new PackedList();
                target.put(sup, list);
            }
            list.add(partIdx, cidx);
        }
    }

    private static byte[] readEntryBytes(InputStream is, long declaredSize) throws IOException {
        if (declaredSize > 0L && declaredSize <= Integer.MAX_VALUE) {
            int expected = (int) declaredSize;
            byte[] exact = new byte[expected];
            int offset = 0;
            while (offset < expected) {
                int r = is.read(exact, offset, expected - offset);
                if (r == -1) {
                    return Arrays.copyOf(exact, offset);
                }
                offset += r;
            }
            int extraByte = is.read();
            if (extraByte == -1) {
                return exact;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream(expected + 65536);
            bos.write(exact, 0, offset);
            bos.write(extraByte);
            byte[] tmp = new byte[16384];
            int r;
            while ((r = is.read(tmp)) != -1) {
                bos.write(tmp, 0, r);
            }
            return bos.toByteArray();
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream(65536);
        byte[] tmp = new byte[16384];
        int r;
        while ((r = is.read(tmp)) != -1) {
            bos.write(tmp, 0, r);
        }
        return bos.toByteArray();
    }

    public String findClassByStrings(String pkgPrefix, String superDesc, String... requiredStrings) {
        int[][] cachedIndices = new int[parts.size()][];
        if (superDesc != null) {
            boolean[] partChecked = new boolean[parts.size()];
            String match = findClassByStringsInIndex(
                    superPriorityIndex.get(superDesc), cachedIndices, partChecked, pkgPrefix, requiredStrings);
            if (match != null) return match;
            return findClassByStringsInIndex(
                    superSdkIndex.get(superDesc), cachedIndices, partChecked, pkgPrefix, requiredStrings);
        }

        for (int p = 0; p < parts.size(); p++) {
            DexPart part = parts.get(p);
            int[] sIdx = resolveRequiredStrings(part, requiredStrings);
            if (sIdx == null) continue;
            cachedIndices[p] = sIdx;

            for (int cidx : part.priorityClsIdxs) {
                String desc = part.clsDescs[cidx];
                if (desc == null || (pkgPrefix != null && !desc.startsWith(pkgPrefix))) continue;
                if (part.classUsesAllStrings(cidx, sIdx)) {
                    return desc;
                }
            }
        }
        // Fallback tier: scan third-party SDK classes (e.g. androidx.recyclerview) only if priority tier missed
        for (int p = 0; p < parts.size(); p++) {
            int[] sIdx = cachedIndices[p];
            if (sIdx == null) continue;
            DexPart part = parts.get(p);
            for (int cidx : part.sdkClsIdxs) {
                String desc = part.clsDescs[cidx];
                if (desc == null || (pkgPrefix != null && !desc.startsWith(pkgPrefix))) continue;
                if (part.classUsesAllStrings(cidx, sIdx)) {
                    return desc;
                }
            }
        }
        return null;
    }

    private String findClassByStringsInIndex(
            PackedList list,
            int[][] cachedIndices,
            boolean[] partChecked,
            String pkgPrefix,
            String[] requiredStrings) {
        if (list == null || list.size == 0) return null;
        for (int i = 0; i < list.size; i++) {
            int p = list.partIdxs[i];
            int cidx = list.clsIdxs[i];
            DexPart part = parts.get(p);
            String desc = part.clsDescs[cidx];
            if (desc == null || (pkgPrefix != null && !desc.startsWith(pkgPrefix))) continue;
            if (!partChecked[p]) {
                partChecked[p] = true;
                cachedIndices[p] = resolveRequiredStrings(part, requiredStrings);
            }
            int[] sIdx = cachedIndices[p];
            if (sIdx != null && part.classUsesAllStrings(cidx, sIdx)) {
                return desc;
            }
        }
        return null;
    }

    private static int[] resolveRequiredStrings(DexPart part, String[] requiredStrings) {
        int[] sIdx = new int[requiredStrings.length];
        for (int i = 0; i < requiredStrings.length; i++) {
            int idx = part.findStringIndex(requiredStrings[i]);
            if (idx < 0) return null;
            sIdx[i] = idx;
        }
        return sIdx;
    }

    public List<FieldInfo> getFields(String classDesc) {
        if (classDesc == null) return Collections.emptyList();
        Long packed = classIndex.get(classDesc);
        if (packed == null) return Collections.emptyList();
        return parts.get((int) (packed >>> 32)).getFields((int) (long) packed);
    }

    public List<MethodInfo> getMethods(String classDesc) {
        if (classDesc == null) return Collections.emptyList();
        Long packed = classIndex.get(classDesc);
        if (packed == null) return Collections.emptyList();
        return parts.get((int) (packed >>> 32)).getMethods((int) (long) packed);
    }

    public String findSingleMethod(String classDesc, Boolean isStatic, String returnDesc, String... paramDescs) {
        String found = null;
        for (MethodInfo m : getMethods(classDesc)) {
            if (m.name.startsWith("<")) continue;
            if (isStatic != null && m.isStatic != isStatic) continue;
            if (returnDesc != null && !returnDesc.equals(m.returnDesc)) continue;
            if (paramDescs != null) {
                if (m.paramDescs.length != paramDescs.length) continue;
                boolean match = true;
                for (int i = 0; i < paramDescs.length; i++) {
                    if (paramDescs[i] != null && !paramDescs[i].equals(m.paramDescs[i])) {
                        match = false;
                        break;
                    }
                }
                if (!match) continue;
            }
            if (found != null && !found.equals(m.name)) return null; // ambiguous
            found = m.name;
        }
        return found;
    }

    public String findMethodByString(String classDesc, String requiredStr, Boolean isStatic, String returnDesc, String... paramDescs) {
        for (MethodInfo m : getMethods(classDesc)) {
            if (m.name.startsWith("<")) continue;
            if (isStatic != null && m.isStatic != isStatic) continue;
            if (returnDesc != null && !returnDesc.equals(m.returnDesc)) continue;
            if (paramDescs != null) {
                if (m.paramDescs.length != paramDescs.length) continue;
                boolean match = true;
                for (int i = 0; i < paramDescs.length; i++) {
                    if (paramDescs[i] != null && !paramDescs[i].equals(m.paramDescs[i])) {
                        match = false;
                        break;
                    }
                }
                if (!match) continue;
            }
            int sIdx = m.dex.findStringIndex(requiredStr);
            if (sIdx >= 0 && m.dex.methodUsesString(m.codeOff, sIdx)) {
                return m.name;
            }
        }
        return null;
    }

    public String findSingleField(String classDesc, Boolean isStatic, String typeDesc) {
        if (typeDesc == null) return null;
        String found = null;
        for (FieldInfo f : getFields(classDesc)) {
            if (isStatic != null && f.isStatic != isStatic) continue;
            if (!typeDesc.equals(f.typeDesc)) continue;
            if (found != null) return null; // ambiguous
            found = f.name;
        }
        return found;
    }

    public interface ClassPredicate {
        boolean test(String desc, List<FieldInfo> fields, List<MethodInfo> methods);
    }

    public String findClassByPredicate(String pkgPrefix, ClassPredicate pred) {
        return findClassByPredicate(pkgPrefix, null, pred);
    }

    public String findClassByPredicate(String pkgPrefix, String superDesc, ClassPredicate pred) {
        boolean includeSdk = pkgPrefix != null && isThirdPartySdkDesc(pkgPrefix);
        if (superDesc != null) {
            PackedList list = (includeSdk ? superSdkIndex : superPriorityIndex).get(superDesc);
            if (list == null) return null;
            for (int i = 0; i < list.size; i++) {
                DexPart part = parts.get(list.partIdxs[i]);
                int cidx = list.clsIdxs[i];
                String desc = part.clsDescs[cidx];
                if (pkgPrefix != null && !desc.startsWith(pkgPrefix)) continue;
                if (pred.test(desc, part.getFields(cidx), part.getMethods(cidx))) {
                    return desc;
                }
            }
            return null;
        }
        for (DexPart part : parts) {
            int[] indices = includeSdk ? part.sdkClsIdxs : part.priorityClsIdxs;
            for (int cidx : indices) {
                String desc = part.clsDescs[cidx];
                if (pkgPrefix != null && !desc.startsWith(pkgPrefix)) continue;
                if (pred.test(desc, part.getFields(cidx), part.getMethods(cidx))) {
                    return desc;
                }
            }
        }
        return null;
    }

    public List<FieldInfo> getWrittenFieldsInMethod(String classDesc, String methodName, String[] paramDescs, String targetClassDesc) {
        List<FieldInfo> out = new ArrayList<>();
        for (MethodInfo m : getMethods(classDesc)) {
            if (!m.name.equals(methodName) || m.codeOff == 0) continue;
            if (paramDescs != null && !java.util.Arrays.equals(m.paramDescs, paramDescs)) continue;
            DexPart part = m.dex;
            int insnsSize = validInsnsSize(part, m.codeOff);
            int insnsOff = m.codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
                if ((op >= 0x59 && op <= 0x5f) && k + 1 < insnsSize) {
                    int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < part.fieldSz) {
                        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                        int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                        int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                        String fc = part.getType(cIdx);
                        if (targetClassDesc == null || targetClassDesc.equals(fc)) {
                            out.add(new FieldInfo(false, part.getString(nIdx), part.getType(tIdx), fc));
                        }
                    }
                }
                k += insnWidth(part.buf, insnsOff, k, insnsSize);
            }
            if (paramDescs != null) break;
        }
        return out;
    }

    public List<FieldInfo> getWrittenStaticFieldsInMethod(String classDesc, String methodName, String[] paramDescs, String targetClassDesc) {
        List<FieldInfo> out = new ArrayList<>();
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null) return out;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            if ((op >= 0x67 && op <= 0x6d) && k + 1 < insnsSize) {
                int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (fIdx < part.fieldSz) {
                    int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                    int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                    int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                    String fc = part.getType(cIdx);
                    if (targetClassDesc == null || targetClassDesc.equals(fc)) {
                        out.add(new FieldInfo(true, part.getString(nIdx), part.getType(tIdx), fc));
                    }
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return out;
    }

    public Map<String, List<FieldInfo>> getWrittenFieldsGroupedByOwner(String classDesc, String methodName, String[] paramDescs) {
        Map<String, List<FieldInfo>> out = new HashMap<>();
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null) return out;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            if ((op >= 0x59 && op <= 0x5f) && k + 1 < insnsSize) {
                int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (fIdx < part.fieldSz) {
                    int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                    int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                    int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                    String fc = part.getType(cIdx);
                    List<FieldInfo> list = out.get(fc);
                    if (list == null) {
                        list = new ArrayList<>();
                        out.put(fc, list);
                    }
                    list.add(new FieldInfo(false, part.getString(nIdx), part.getType(tIdx), fc));
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return out;
    }

    public List<FieldInfo> getReadInstanceFieldsInMethod(String classDesc, String methodName, String[] paramDescs, String targetClassDesc) {
        List<FieldInfo> out = new ArrayList<>();
        for (MethodInfo m : getMethods(classDesc)) {
            if (!m.name.equals(methodName) || m.codeOff == 0) continue;
            if (paramDescs != null && !java.util.Arrays.equals(m.paramDescs, paramDescs)) continue;
            DexPart part = m.dex;
            int insnsSize = validInsnsSize(part, m.codeOff);
            int insnsOff = m.codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
                if ((op >= 0x52 && op <= 0x58) && k + 1 < insnsSize) {
                    int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < part.fieldSz) {
                        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                        int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                        int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                        String fc = part.getType(cIdx);
                        if (targetClassDesc == null || targetClassDesc.equals(fc)) {
                            out.add(new FieldInfo(false, part.getString(nIdx), part.getType(tIdx), fc));
                        }
                    }
                }
                k += insnWidth(part.buf, insnsOff, k, insnsSize);
            }
            if (paramDescs != null) break;
        }
        return out;
    }

    public List<FieldInfo> getReadStaticFieldsInMethod(String classDesc, String methodName, String[] paramDescs, String targetClassDesc) {
        List<FieldInfo> out = new ArrayList<>();
        for (MethodInfo m : getMethods(classDesc)) {
            if (!m.name.equals(methodName) || m.codeOff == 0) continue;
            if (paramDescs != null && !java.util.Arrays.equals(m.paramDescs, paramDescs)) continue;
            DexPart part = m.dex;
            int insnsSize = validInsnsSize(part, m.codeOff);
            int insnsOff = m.codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
                if ((op >= 0x60 && op <= 0x66) && k + 1 < insnsSize) {
                    int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < part.fieldSz) {
                        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                        int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                        int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                        String fc = part.getType(cIdx);
                        if (targetClassDesc == null || targetClassDesc.equals(fc)) {
                            out.add(new FieldInfo(true, part.getString(nIdx), part.getType(tIdx), fc));
                        }
                    }
                }
                k += insnWidth(part.buf, insnsOff, k, insnsSize);
            }
            if (paramDescs != null) break;
        }
        return out;
    }

    public String getSuperClass(String classDesc) {
        if (classDesc == null) return null;
        Long packed = classIndex.get(classDesc);
        if (packed == null) return null;
        return parts.get((int) (packed >>> 32)).getSuper((int) (long) packed);
    }

    public boolean isSubclassOf(String classDesc, String targetSuperDesc) {
        if (classDesc == null || targetSuperDesc == null) return false;
        String cur = classDesc;
        for (int hop = 0; hop < 8 && cur != null; hop++) {
            if (targetSuperDesc.equals(cur)) return true;
            cur = getSuperClass(cur);
        }
        return false;
    }

    public List<String> getInterfaces(String classDesc) {
        if (classDesc == null) return Collections.emptyList();
        Long packed = classIndex.get(classDesc);
        if (packed == null) return Collections.emptyList();
        return parts.get((int) (packed >>> 32)).getInterfaces((int) (long) packed);
    }

    public boolean isAssignableTo(String classDesc, String targetDesc) {
        if (classDesc == null || targetDesc == null) return false;
        if (targetDesc.equals(classDesc)) return true;
        Set<String> visited = new HashSet<>();
        java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>();
        queue.add(classDesc);
        visited.add(classDesc);
        while (!queue.isEmpty() && visited.size() <= 64) {
            String cur = queue.poll();
            String sup = getSuperClass(cur);
            if (sup != null) {
                if (targetDesc.equals(sup)) return true;
                if (visited.add(sup)) queue.add(sup);
            }
            for (String iface : getInterfaces(cur)) {
                if (targetDesc.equals(iface)) return true;
                if (visited.add(iface)) queue.add(iface);
            }
        }
        return false;
    }

    private MethodInfo findCodeMethod(String classDesc, String methodName, String[] paramDescs) {
        if (classDesc == null || methodName == null) return null;
        for (MethodInfo m : getMethods(classDesc)) {
            if (!m.name.equals(methodName) || m.codeOff == 0) continue;
            if (paramDescs != null && !java.util.Arrays.equals(m.paramDescs, paramDescs)) continue;
            return m;
        }
        return null;
    }

    public int findMethodId(
            DexPart part, String ownerDesc, String methodName, String returnDesc, String... paramDescs) {
        if (part == null || ownerDesc == null || methodName == null || returnDesc == null) return -1;
        String[] expectedParams = paramDescs != null ? paramDescs : new String[0];
        for (int i = 0; i < part.methSz; i++) {
            int off = part.methOff + i * 8;
            int cIdx = part.buf.getShort(off) & 0xFFFF;
            if (!ownerDesc.equals(part.getType(cIdx))) continue;
            int nIdx = part.buf.getInt(off + 4);
            if (!methodName.equals(part.getString(nIdx))) continue;
            int pIdx = part.buf.getShort(off + 2) & 0xFFFF;
            if (!returnDesc.equals(part.getProtoReturn(pIdx))) continue;
            if (java.util.Arrays.equals(expectedParams, part.getProtoParams(pIdx))) {
                return i;
            }
        }
        return -1;
    }

    public int countCallsToMethodId(MethodInfo m, int targetMethodId) {
        if (m == null || m.codeOff == 0 || targetMethodId < 0) return 0;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        int count = 0;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            if (((op >= 0x6e && op <= 0x72) || (op >= 0x74 && op <= 0x78)) && k + 1 < insnsSize) {
                int mIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (mIdx == targetMethodId) {
                    count++;
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return count;
    }

    public List<MethodRef> getCalledMethodsInMethod(String classDesc, String methodName, String[] paramDescs, String targetOwnerDesc) {
        List<MethodRef> out = new ArrayList<>();
        if (classDesc == null || methodName == null) return out;
        for (MethodInfo m : getMethods(classDesc)) {
            if (!m.name.equals(methodName) || m.codeOff == 0) continue;
            if (paramDescs != null && !java.util.Arrays.equals(m.paramDescs, paramDescs)) continue;
            DexPart part = m.dex;
            int insnsSize = validInsnsSize(part, m.codeOff);
            int insnsOff = m.codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
                if (((op >= 0x6e && op <= 0x72) || (op >= 0x74 && op <= 0x78)) && k + 1 < insnsSize) {
                    int mIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (mIdx < part.methSz) {
                        int cIdx = part.buf.getShort(part.methOff + mIdx * 8) & 0xFFFF;
                        int pIdx = part.buf.getShort(part.methOff + mIdx * 8 + 2) & 0xFFFF;
                        int nIdx = part.buf.getInt(part.methOff + mIdx * 8 + 4);
                        String owner = part.getType(cIdx);
                        if (targetOwnerDesc == null || targetOwnerDesc.equals(owner)) {
                            out.add(new MethodRef(owner, part.getString(nIdx), part.getProtoParams(pIdx), part.getProtoReturn(pIdx)));
                        }
                    }
                }
                k += insnWidth(part.buf, insnsOff, k, insnsSize);
            }
            if (paramDescs != null) break;
        }
        return out;
    }

    public boolean methodHasOpcode(String classDesc, String methodName, String[] paramDescs, int... opcodes) {
        if (opcodes == null || opcodes.length == 0) return false;
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null) return false;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            for (int target : opcodes) {
                if (op == target) {
                    return true;
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return false;
    }

    public String findReadFieldBeforeCall(String classDesc, String methodName, String[] paramDescs,
                                          String fieldTypeDesc, String callOwnerDesc, String callMethodName) {
        return findReadFieldBeforeCall(classDesc, methodName, paramDescs,
                classDesc, fieldTypeDesc, callOwnerDesc, callMethodName);
    }

    public String findReadFieldBeforeCall(String classDesc, String methodName, String[] paramDescs,
                                          String targetFieldOwnerDesc, String fieldTypeDesc,
                                          String callOwnerDesc, String callMethodName) {
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null) return null;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        String fieldOwner = targetFieldOwnerDesc != null ? targetFieldOwnerDesc : classDesc;
        String lastField = null;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            if ((op >= 0x52 && op <= 0x58) && k + 1 < insnsSize) {
                int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (fIdx < part.fieldSz) {
                    int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                    int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                    int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                    if (fieldOwner.equals(part.getType(cIdx))
                            && (fieldTypeDesc == null || fieldTypeDesc.equals(part.getType(tIdx)))) {
                        lastField = part.getString(nIdx);
                    }
                }
            } else if (((op >= 0x6e && op <= 0x72) || (op >= 0x74 && op <= 0x78)) && k + 1 < insnsSize) {
                int mIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (mIdx < part.methSz) {
                    int cIdx = part.buf.getShort(part.methOff + mIdx * 8) & 0xFFFF;
                    int nIdx = part.buf.getInt(part.methOff + mIdx * 8 + 4);
                    String owner = part.getType(cIdx);
                    String name = part.getString(nIdx);
                    if ((callOwnerDesc == null || callOwnerDesc.equals(owner))
                            && (callMethodName == null || callMethodName.equals(name))
                            && lastField != null) {
                        return lastField;
                    }
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return null;
    }

    public Set<String> getInstantiatedTypesInClass(String classDesc) {
        Set<String> out = new LinkedHashSet<>();
        if (classDesc == null) return out;
        for (MethodInfo m : getMethods(classDesc)) {
            if (m.codeOff == 0) continue;
            DexPart part = m.dex;
            int insnsSize = validInsnsSize(part, m.codeOff);
            int insnsOff = m.codeOff + 16;
            int k = 0;
            while (k < insnsSize) {
                int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
                if (op == 0x22 && k + 1 < insnsSize) {
                    int tIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    String type = part.getType(tIdx);
                    if (type != null && type.startsWith("L")) {
                        out.add(type);
                    }
                }
                k += insnWidth(part.buf, insnsOff, k, insnsSize);
            }
        }
        return out;
    }

    public String findFieldWrittenAfterNewInstance(
            String classDesc, String targetNewTypeDesc, String fieldOwnerDesc) {
        if (classDesc == null || targetNewTypeDesc == null || fieldOwnerDesc == null) return null;
        for (MethodInfo m : getMethods(classDesc)) {
            if (m.codeOff == 0) continue;
            DexPart part = m.dex;
            int insnsSize = validInsnsSize(part, m.codeOff);
            int insnsOff = m.codeOff + 16;
            int newReg = -1;
            int k = 0;
            while (k < insnsSize) {
                int unit = part.buf.getShort(insnsOff + k * 2) & 0xFFFF;
                int op = unit & 0xFF;
                if (op == 0x22 && k + 1 < insnsSize) {
                    int tIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (targetNewTypeDesc.equals(part.getType(tIdx))) {
                        newReg = (unit >> 8) & 0xFF;
                    } else if (((unit >> 8) & 0xFF) == newReg) {
                        newReg = -1;
                    }
                } else if (newReg >= 0 && op == 0x5b && k + 1 < insnsSize) { // iput-object
                    int srcReg = (unit >> 8) & 0xF;
                    int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (srcReg == newReg && fIdx < part.fieldSz) {
                        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                        if (fieldOwnerDesc.equals(part.getType(cIdx))) {
                            int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                            return part.getString(nIdx);
                        }
                    }
                }
                k += insnWidth(part.buf, insnsOff, k, insnsSize);
            }
        }
        return null;
    }

    public String findReceiverFieldInMethod(
            String classDesc, String methodName, String[] paramDescs, String targetOwnerDesc) {
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null || targetOwnerDesc == null) return null;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        Map<Integer, String> regToField = new HashMap<>();
        int k = 0;
        while (k < insnsSize) {
            int unit = part.buf.getShort(insnsOff + k * 2) & 0xFFFF;
            int op = unit & 0xFF;
            if (op == 0x54 && k + 1 < insnsSize) { // iget-object
                int dstReg = (unit >> 8) & 0xF;
                int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (fIdx < part.fieldSz) {
                    int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                    int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                    String owner = part.getType(cIdx);
                    if (classDesc.equals(owner)) {
                        regToField.put(dstReg, part.getString(nIdx));
                    } else if (targetOwnerDesc.equals(owner)) {
                        String recv = regToField.get((unit >> 12) & 0xF);
                        if (recv != null) return recv;
                    }
                }
            } else if ((op >= 0x52 && op <= 0x58) && k + 1 < insnsSize) {
                int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (fIdx < part.fieldSz) {
                    int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                    if (targetOwnerDesc.equals(part.getType(cIdx))) {
                        String recv = regToField.get((unit >> 12) & 0xF);
                        if (recv != null) return recv;
                    }
                }
                regToField.remove((unit >> 8) & 0xF);
            } else if (op == 0x1f && k + 1 < insnsSize) { // check-cast
                int reg = (unit >> 8) & 0xFF;
                int tIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (targetOwnerDesc.equals(part.getType(tIdx))) {
                    String recv = regToField.get(reg);
                    if (recv != null) return recv;
                }
            } else if (op == 0x07) { // move-object
                int dst = (unit >> 8) & 0xF;
                String f = regToField.get((unit >> 12) & 0xF);
                if (f != null) regToField.put(dst, f);
                else regToField.remove(dst);
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return null;
    }

    public List<String> getReadObjectFieldsAfterConstInt(
            String classDesc, String methodName, String[] paramDescs,
            String ownerDesc, int targetConst, int maxFields) {
        return getReadFieldsAfterConstIntByOpcode(
                classDesc, methodName, paramDescs, ownerDesc, targetConst, maxFields, 0x54, false);
    }

    public List<String> getReadIntFieldsAfterConstInt(
            String classDesc, String methodName, String[] paramDescs,
            String ownerDesc, int targetConst, int maxFields) {
        return getReadFieldsAfterConstIntByOpcode(
                classDesc, methodName, paramDescs, ownerDesc, targetConst, maxFields, 0x52, true);
    }

    private List<String> getReadFieldsAfterConstIntByOpcode(
            String classDesc, String methodName, String[] paramDescs,
            String ownerDesc, int targetConst, int maxFields, int targetOpcode, boolean distinctOnly) {
        List<String> out = new ArrayList<>();
        if (maxFields <= 0) return out;
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null) return out;
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        boolean matched = false;
        int k = 0;
        while (k < insnsSize && out.size() < maxFields) {
            int unit = part.buf.getShort(insnsOff + k * 2) & 0xFFFF;
            int op = unit & 0xFF;
            if (!matched) {
                if (matchesConstIntAt(part, insnsOff, k, insnsSize, unit, op, targetConst)) {
                    matched = true;
                }
            } else {
                if (op == 0x0e || op == 0x0f || op == 0x10 || op == 0x11) {
                    break;
                }
                if (op == 0x14 && k + 2 < insnsSize) {
                    int val = part.buf.getInt(insnsOff + (k + 1) * 2);
                    if (isLikelyTlConstructorConst(val)) break;
                } else if (op == targetOpcode && k + 1 < insnsSize) {
                    int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < part.fieldSz) {
                        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                        int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                        if (ownerDesc == null || ownerDesc.equals(part.getType(cIdx))) {
                            String name = part.getString(nIdx);
                            if (name != null && (!distinctOnly || !out.contains(name))) {
                                out.add(name);
                            }
                        }
                    }
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return out;
    }

    public String findReadStaticFieldBeforeString(String classDesc, String methodName, String[] paramDescs,
                                                  String targetOwnerDesc, String fieldTypeDesc, String targetString) {
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null || targetString == null) return null;
        DexPart part = m.dex;
        int strIdx = part.findStringIndex(targetString);
        if (strIdx < 0) return null;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        String lastField = null;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            if ((op >= 0x60 && op <= 0x66) && k + 1 < insnsSize) {
                int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                if (fIdx < part.fieldSz) {
                    int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                    int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                    int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                    if (targetOwnerDesc.equals(part.getType(cIdx))
                            && (fieldTypeDesc == null || fieldTypeDesc.equals(part.getType(tIdx)))) {
                        lastField = part.getString(nIdx);
                    }
                }
            } else if (readConstStringIdx(part, insnsOff, k, insnsSize, op) == strIdx) {
                return lastField;
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return null;
    }

    /**
     * Scans a method for the last read int field (or synthetic static int getter) on ownerDesc
     * present in allowedFieldNames immediately preceding a load of targetString.
     */
    public String findReadRowFieldBeforeString(
            String classDesc, String methodName, String[] paramDescs,
            String ownerDesc, Set<String> allowedFieldNames,
            Map<String, String> syntheticGetters, String targetString) {
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null || ownerDesc == null || allowedFieldNames == null || targetString == null) {
            return null;
        }
        DexPart part = m.dex;
        int strIdx = part.findStringIndex(targetString);
        if (strIdx < 0) return null;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        String lastField = null;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            String readField = readRowFieldAt(part, insnsOff, k, insnsSize, op, ownerDesc, allowedFieldNames, syntheticGetters);
            if (readField != null) {
                lastField = readField;
            } else if (readConstStringIdx(part, insnsOff, k, insnsSize, op) == strIdx) {
                return lastField;
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return null;
    }

    /**
     * Scans a method for the last read int field (or synthetic static int getter) on ownerDesc
     * present in allowedFieldNames immediately preceding a load of targetInt.
     */
    public String findReadRowFieldBeforeIntConst(
            String classDesc, String methodName, String[] paramDescs,
            String ownerDesc, Set<String> allowedFieldNames,
            Map<String, String> syntheticGetters, int targetInt) {
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null || ownerDesc == null || allowedFieldNames == null) {
            return null;
        }
        DexPart part = m.dex;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        String lastField = null;
        int k = 0;
        while (k < insnsSize) {
            int unit = part.buf.getShort(insnsOff + k * 2) & 0xFFFF;
            int op = unit & 0xFF;
            String readField = readRowFieldAt(part, insnsOff, k, insnsSize, op, ownerDesc, allowedFieldNames, syntheticGetters);
            if (readField != null) {
                lastField = readField;
            } else if (matchesConstIntAt(part, insnsOff, k, insnsSize, unit, op, targetInt)) {
                return lastField;
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return null;
    }

    private static String readRowFieldAt(
            DexPart part, int insnsOff, int k, int insnsSize, int op,
            String ownerDesc, Set<String> allowedFieldNames, Map<String, String> syntheticGetters) {
        if ((op >= 0x52 && op <= 0x58) && k + 1 < insnsSize) {
            int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
            if (fIdx < part.fieldSz) {
                int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                if (ownerDesc.equals(part.getType(cIdx)) && "I".equals(part.getType(tIdx))) {
                    String fn = part.getString(nIdx);
                    if (allowedFieldNames.contains(fn)) {
                        return fn;
                    }
                }
            }
        } else if ((op == 0x71 || op == 0x77) && k + 1 < insnsSize
                && syntheticGetters != null && !syntheticGetters.isEmpty()) {
            int mIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
            if (mIdx < part.methSz) {
                int cIdx = part.buf.getShort(part.methOff + mIdx * 8) & 0xFFFF;
                int pIdx = part.buf.getShort(part.methOff + mIdx * 8 + 2) & 0xFFFF;
                int nIdx = part.buf.getInt(part.methOff + mIdx * 8 + 4);
                if (ownerDesc.equals(part.getType(cIdx))
                        && pIdx < part.protoSz
                        && "I".equals(part.getProtoReturn(pIdx))) {
                    String[] params = part.getProtoParams(pIdx);
                    if (params.length == 1 && ownerDesc.equals(params[0])) {
                        return syntheticGetters.get(part.getString(nIdx));
                    }
                }
            }
        }
        return null;
    }

    private static boolean matchesConstIntAt(
            DexPart part, int insnsOff, int k, int insnsSize, int unit, int op, int target) {
        if (op == 0x12) {
            int val = (unit >> 12) & 0xF;
            if (val >= 8) val -= 16;
            return val == target;
        } else if (op == 0x13 && k + 1 < insnsSize) {
            return part.buf.getShort(insnsOff + (k + 1) * 2) == target;
        } else if (op == 0x14 && k + 2 < insnsSize) {
            return part.buf.getInt(insnsOff + (k + 1) * 2) == target;
        } else if (op == 0x15 && k + 1 < insnsSize) {
            return ((part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF) << 16) == target;
        }
        return false;
    }

    /**
     * Scans a method for the first static field written on targetOwnerDesc (optionally matching
     * fieldTypeDesc) within maxInsns instructions after loading targetString.
     */
    public FieldInfo findStaticFieldWrittenAfterString(
            String classDesc, String methodName, String[] paramDescs,
            String targetString, String targetOwnerDesc, String fieldTypeDesc, int maxInsns) {
        return findFieldWrittenAfterString(
                classDesc, methodName, paramDescs, targetString, targetOwnerDesc, fieldTypeDesc, maxInsns, true);
    }

    /**
     * Scans a method for the first instance field written on targetOwnerDesc (optionally matching
     * fieldTypeDesc) within maxInsns instructions after loading targetString.
     */
    public FieldInfo findInstanceFieldWrittenAfterString(
            String classDesc, String methodName, String[] paramDescs,
            String targetString, String targetOwnerDesc, String fieldTypeDesc, int maxInsns) {
        return findFieldWrittenAfterString(
                classDesc, methodName, paramDescs, targetString, targetOwnerDesc, fieldTypeDesc, maxInsns, false, true);
    }

    public FieldInfo findInstanceFieldWrittenAfterString(
            String classDesc, String methodName, String[] paramDescs,
            String targetString, String targetOwnerDesc, String fieldTypeDesc,
            int maxInsns, boolean resetOnOtherString) {
        return findFieldWrittenAfterString(
                classDesc, methodName, paramDescs, targetString, targetOwnerDesc, fieldTypeDesc, maxInsns, false, resetOnOtherString);
    }

    private FieldInfo findFieldWrittenAfterString(
            String classDesc, String methodName, String[] paramDescs,
            String targetString, String targetOwnerDesc, String fieldTypeDesc,
            int maxInsns, boolean isStatic) {
        return findFieldWrittenAfterString(
                classDesc, methodName, paramDescs, targetString, targetOwnerDesc, fieldTypeDesc, maxInsns, isStatic, true);
    }

    private FieldInfo findFieldWrittenAfterString(
            String classDesc, String methodName, String[] paramDescs,
            String targetString, String targetOwnerDesc, String fieldTypeDesc,
            int maxInsns, boolean isStatic, boolean resetOnOtherString) {
        MethodInfo m = findCodeMethod(classDesc, methodName, paramDescs);
        if (m == null || targetString == null || maxInsns <= 0) return null;
        DexPart part = m.dex;
        int strIdx = part.findStringIndex(targetString);
        if (strIdx < 0) return null;
        int insnsSize = validInsnsSize(part, m.codeOff);
        int insnsOff = m.codeOff + 16;
        int minOp = isStatic ? 0x67 : 0x59;
        int maxOp = isStatic ? 0x6d : 0x5f;
        int remaining = 0;
        int k = 0;
        while (k < insnsSize) {
            int op = part.buf.getShort(insnsOff + k * 2) & 0xFF;
            int sIdx = readConstStringIdx(part, insnsOff, k, insnsSize, op);
            if (sIdx == strIdx) {
                remaining = maxInsns;
            } else if (sIdx >= 0 && resetOnOtherString) {
                remaining = 0;
            } else if (remaining > 0) {
                remaining--;
                if ((op >= minOp && op <= maxOp) && k + 1 < insnsSize) {
                    int fIdx = part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
                    if (fIdx < part.fieldSz) {
                        int cIdx = part.buf.getShort(part.fieldOff + fIdx * 8) & 0xFFFF;
                        int tIdx = part.buf.getShort(part.fieldOff + fIdx * 8 + 2) & 0xFFFF;
                        int nIdx = part.buf.getInt(part.fieldOff + fIdx * 8 + 4);
                        String owner = part.getType(cIdx);
                        String type = part.getType(tIdx);
                        if ((targetOwnerDesc == null || targetOwnerDesc.equals(owner))
                                && (fieldTypeDesc == null || fieldTypeDesc.equals(type))) {
                            return new FieldInfo(isStatic, part.getString(nIdx), type, owner);
                        }
                    }
                }
            }
            k += insnWidth(part.buf, insnsOff, k, insnsSize);
        }
        return null;
    }

    public FieldInfo findInstanceFieldReadAfterString(
            String classDesc, String methodName, String[] params,
            String anchor, String targetOwner, String typeDesc, int maxCodeUnits) {
        MethodInfo method = findCodeMethod(classDesc, methodName, params);
        if (method == null || anchor == null || maxCodeUnits <= 0) return null;
        DexPart part = method.dex;
        int strIdx = part.findStringIndex(anchor);
        if (strIdx < 0) return null;
        int size = validInsnsSize(part, method.codeOff);
        int offset = method.codeOff + 16;
        int until = -1;
        FieldInfo found = null;
        for (int k = 0; k < size;) {
            int op = part.buf.getShort(offset + k * 2) & 0xFF;
            int constant = readConstStringIdx(part, offset, k, size, op);
            if (constant >= 0) {
                until = constant == strIdx ? k + maxCodeUnits : -1;
            } else if (until >= k && op >= 0x52 && op <= 0x58 && k + 1 < size) {
                FieldInfo candidate = dexField(part,
                        part.buf.getShort(offset + (k + 1) * 2) & 0xFFFF, false);
                if (candidate != null && candidate.ownerDesc.equals(targetOwner)
                        && candidate.typeDesc.equals(typeDesc)) {
                    if (found != null && !found.name.equals(candidate.name)) return null;
                    found = candidate;
                    until = -1;
                }
            }
            k += insnWidth(part.buf, offset, k, size);
        }
        return found;
    }

    public FieldInfo findInstanceFieldWrittenBeforeString(
            String classDesc, String methodName, String[] params,
            String anchor, String targetOwner, String typeDesc, int maxCodeUnits) {
        MethodInfo method = findCodeMethod(classDesc, methodName, params);
        if (method == null || anchor == null || maxCodeUnits <= 0) return null;
        DexPart part = method.dex;
        int strIdx = part.findStringIndex(anchor);
        if (strIdx < 0) return null;
        int size = validInsnsSize(part, method.codeOff);
        int offset = method.codeOff + 16;
        FieldInfo recent = null;
        int recentAt = -1;
        FieldInfo found = null;
        for (int k = 0; k < size;) {
            int op = part.buf.getShort(offset + k * 2) & 0xFF;
            if (op >= 0x59 && op <= 0x5f && k + 1 < size) {
                FieldInfo candidate = dexField(part,
                        part.buf.getShort(offset + (k + 1) * 2) & 0xFFFF, false);
                if (candidate != null && candidate.ownerDesc.equals(targetOwner)
                        && candidate.typeDesc.equals(typeDesc)) {
                    recent = candidate;
                    recentAt = k;
                }
            }
            if (readConstStringIdx(part, offset, k, size, op) == strIdx
                    && recent != null && k - recentAt <= maxCodeUnits) {
                if (found != null && !found.name.equals(recent.name)) return null;
                found = recent;
            }
            k += insnWidth(part.buf, offset, k, size);
        }
        return found;
    }

    public FieldInfo findInstanceFieldWrittenAfterConstInt(
            String classDesc, String methodName, String[] params,
            int anchor, String targetOwner, String typeDesc, int maxCodeUnits) {
        MethodInfo method = findCodeMethod(classDesc, methodName, params);
        if (method == null || maxCodeUnits <= 0) return null;
        DexPart part = method.dex;
        int size = validInsnsSize(part, method.codeOff);
        int offset = method.codeOff + 16;
        int until = -1;
        FieldInfo found = null;
        for (int k = 0; k < size;) {
            int unit = part.buf.getShort(offset + k * 2) & 0xFFFF;
            int op = unit & 0xFF;
            if (matchesConstIntAt(part, offset, k, size, unit, op, anchor)) {
                until = k + maxCodeUnits;
            } else if (until >= k && op >= 0x59 && op <= 0x5f && k + 1 < size) {
                FieldInfo candidate = dexField(part,
                        part.buf.getShort(offset + (k + 1) * 2) & 0xFFFF, false);
                if (candidate != null && candidate.ownerDesc.equals(targetOwner)
                        && candidate.typeDesc.equals(typeDesc)) {
                    if (found != null && !found.name.equals(candidate.name)) return null;
                    found = candidate;
                    until = -1;
                }
            }
            k += insnWidth(part.buf, offset, k, size);
        }
        return found;
    }

    private static FieldInfo dexField(DexPart part, int index, boolean staticField) {
        if (index < 0 || index >= part.fieldSz) return null;
        int base = part.fieldOff + index * 8;
        return new FieldInfo(staticField,
                part.getString(part.buf.getInt(base + 4)),
                part.getType(part.buf.getShort(base + 2) & 0xFFFF),
                part.getType(part.buf.getShort(base) & 0xFFFF));
    }

    private static int validInsnsSize(DexPart part, int codeOff) {
        if (part == null || codeOff <= 0 || codeOff + 16 > part.data.length) return 0;
        int insnsSize = part.buf.getInt(codeOff + 12);
        if (insnsSize <= 0) return 0;
        long endByte = (long) codeOff + 16L + (long) insnsSize * 2L;
        if (endByte > part.data.length) return 0;
        return insnsSize;
    }

    private static int readConstStringIdx(
            DexPart part, int insnsOff, int k, int insnsSize, int op) {
        if ((op == 0x1a || op == 0x1b) && k + 1 < insnsSize) {
            return (op == 0x1a)
                    ? (part.buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF)
                    : (k + 2 < insnsSize ? part.buf.getInt(insnsOff + (k + 1) * 2) : -1);
        }
        return -1;
    }

    private static final int[] OPCODE_WIDTH = new int[]{
            // 0x00..0x0f
            1, 1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 1, 1, 1, 1, 1,
            // 0x10..0x1f
            1, 1, 1, 2, 3, 2, 2, 3, 5, 2, 2, 3, 2, 1, 1, 2,
            // 0x20..0x2f
            2, 1, 2, 2, 3, 3, 3, 1, 1, 2, 3, 3, 3, 2, 2, 2,
            // 0x30..0x3f
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1,
            // 0x40..0x4f
            1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0x50..0x5f
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0x60..0x6f
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3,
            // 0x70..0x7f
            3, 3, 3, 1, 3, 3, 3, 3, 3, 1, 1, 1, 1, 1, 1, 1,
            // 0x80..0x8f
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0x90..0x9f
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0xa0..0xaf
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0xb0..0xbf
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0xc0..0xcf
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0xd0..0xdf
            2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            // 0xe0..0xef
            2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            // 0xf0..0xff
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 4, 4, 3, 3, 2, 2
    };

    public static int insnWidth(ByteBuffer buf, int insnsOff, int k, int insnsSize) {
        int unit = buf.getShort(insnsOff + k * 2) & 0xFFFF;
        if (unit == 0x0100 && k + 1 < insnsSize) {
            int size = buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
            return Math.max(1, 4 + size * 2);
        } else if (unit == 0x0200 && k + 1 < insnsSize) {
            int size = buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFF;
            return Math.max(1, 2 + size * 4);
        } else if (unit == 0x0300 && k + 3 < insnsSize) {
            long elemWidth = buf.getShort(insnsOff + (k + 1) * 2) & 0xFFFFL;
            long size = buf.getInt(insnsOff + (k + 2) * 2) & 0xFFFFFFFFL;
            long units = 4L + (size * elemWidth + 1L) / 2L;
            return (units <= 0 || units > insnsSize - k) ? (insnsSize - k) : (int) units;
        }
        return OPCODE_WIDTH[unit & 0xFF];
    }

    public static String descToJava(String desc) {
        if (desc == null) return null;
        if (desc.startsWith("L") && desc.endsWith(";")) {
            return desc.substring(1, desc.length() - 1).replace('/', '.');
        }
        return desc;
    }

    public static String javaToDesc(String name) {
        if (name == null) return null;
        return "L" + name.replace('.', '/') + ";";
    }

    private static int readUleb128(byte[] data, int[] pos) {
        int result = 0;
        int shift = 0;
        int p = pos[0];
        int count = 0;
        while (p >= 0 && p < data.length && count < 5) {
            int b = data[p++] & 0xFF;
            result |= (b & 0x7F) << shift;
            count++;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        pos[0] = p;
        return result;
    }
}
