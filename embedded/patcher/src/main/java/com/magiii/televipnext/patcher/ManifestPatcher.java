package com.magiii.televipnext.patcher;

import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;

/**
 * Mutates binary {@code AndroidManifest.xml} using ARSCLib to swap
 * {@code android:appComponentFactory} and optionally rename the package ID along with
 * package-scoped permissions, provider authorities, task affinities, and relative component names.
 */
public final class ManifestPatcher {

    public static final String TARGET_APP_COMPONENT_FACTORY =
            "com.magiii.televipnext.embedded.bootstrap.EmbeddedAppComponentFactory";

    static final int ATTR_LABEL = 0x01010001;
    static final int ATTR_NAME = 0x01010003;
    static final int ATTR_PERMISSION = 0x01010006;
    static final int ATTR_READ_PERMISSION = 0x01010007;
    static final int ATTR_WRITE_PERMISSION = 0x01010008;
    static final int ATTR_TASK_AFFINITY = 0x01010012;
    static final int ATTR_AUTHORITIES = 0x01010018;
    static final int ATTR_TARGET_PACKAGE = 0x01010021;
    static final int ATTR_EXTRACT_NATIVE_LIBS = 0x010104ea;
    static final int ATTR_APP_COMPONENT_FACTORY = 0x0101057a;

    private static final int[] SCOPED_STRING_ATTRS = {
            ATTR_PERMISSION,
            ATTR_READ_PERMISSION,
            ATTR_WRITE_PERMISSION,
            ATTR_TASK_AFFINITY,
            ATTR_TARGET_PACKAGE
    };

    private static final Set<String> COMPONENT_TAGS = Set.of(
            "application", "activity", "activity-alias", "service", "receiver", "provider");

    public static final class Result {
        public final byte[] patchedBytes;
        public final String originalPackageName;
        public final String packageName;
        public final String appLabel;
        public final String originalAppComponentFactory;
        public final boolean extractNativeLibs;

        Result(
                byte[] patchedBytes,
                String originalPackageName,
                String packageName,
                String appLabel,
                String originalAppComponentFactory,
                boolean extractNativeLibs) {
            this.patchedBytes = patchedBytes;
            this.originalPackageName = originalPackageName;
            this.packageName = packageName;
            this.appLabel = appLabel;
            this.originalAppComponentFactory = originalAppComponentFactory;
            this.extractNativeLibs = extractNativeLibs;
        }
    }

    private ManifestPatcher() {}

    public static Result patch(byte[] manifestBytes) throws IOException {
        return patch(manifestBytes, null, null);
    }

    public static Result patch(byte[] manifestBytes, String targetPackageName) throws IOException {
        return patch(manifestBytes, targetPackageName, null);
    }

    public static Result patch(byte[] manifestBytes, String targetPackageName, String targetAppLabel)
            throws IOException {
        if (manifestBytes == null || manifestBytes.length == 0) {
            throw new IllegalArgumentException("AndroidManifest.xml bytes are empty");
        }

        AndroidManifestBlock manifest = AndroidManifestBlock.load(new ByteArrayInputStream(manifestBytes));
        String originalPackageName = manifest.getPackageName();
        if (originalPackageName == null) {
            originalPackageName = "";
        }

        String finalPackageName = originalPackageName;
        String requested = targetPackageName != null ? targetPackageName.trim() : "";
        if (!requested.isEmpty() && !requested.equals(originalPackageName)) {
            manifest.setPackageName(requested);
            ResXmlElement root = manifest.getManifestElement();
            if (root != null) {
                rewriteElementRecursive(root, originalPackageName, requested);
            }
            finalPackageName = requested;
        }

        ResXmlElement appElement = manifest.getApplicationElement();
        if (appElement == null) {
            throw new IllegalArgumentException("AndroidManifest.xml has no <application> element");
        }

        String appliedLabel = "";
        String requestedLabel = targetAppLabel != null ? targetAppLabel.trim() : "";
        if (!requestedLabel.isEmpty()) {
            ResXmlAttribute appLabelAttr = appElement.searchAttributeByResourceId(ATTR_LABEL);
            int origLabelRefId = (appLabelAttr != null && appLabelAttr.getValueType() == com.reandroid.arsc.value.ValueType.REFERENCE)
                    ? appLabelAttr.getData()
                    : 0;
            appElement.getOrCreateAndroidAttribute("label", ATTR_LABEL).setValueAsString(requestedLabel);
            rewriteComponentLabels(appElement, origLabelRefId, requestedLabel);
            appliedLabel = requestedLabel;
        }

        ResXmlAttribute existingFactory = appElement.searchAttributeByResourceId(ATTR_APP_COMPONENT_FACTORY);
        String originalFactory = "";
        if (existingFactory != null) {
            String raw = existingFactory.getValueAsString();
            if (raw != null) {
                originalFactory = raw;
            }
        }

        ResXmlAttribute extractAttr = appElement.searchAttributeByResourceId(ATTR_EXTRACT_NATIVE_LIBS);
        boolean extractNativeLibs = extractAttr != null && extractAttr.getValueAsBoolean();

        ResXmlAttribute targetAttr = appElement.getOrCreateAndroidAttribute(
                "appComponentFactory", ATTR_APP_COMPONENT_FACTORY);
        targetAttr.setValueAsString(TARGET_APP_COMPONENT_FACTORY);

        manifest.refresh();
        return new Result(
                manifest.getBytes(),
                originalPackageName,
                finalPackageName,
                appliedLabel,
                originalFactory,
                extractNativeLibs);
    }

    private static void rewriteComponentLabels(ResXmlElement appElement, int origLabelRefId, String newLabel) {
        Iterator<?> children = appElement.getElements();
        while (children != null && children.hasNext()) {
            Object next = children.next();
            if (!(next instanceof ResXmlElement child)) continue;
            String tag = child.getName();
            if (!"activity".equals(tag) && !"activity-alias".equals(tag)) continue;
            ResXmlAttribute labelAttr = child.searchAttributeByResourceId(ATTR_LABEL);
            if (labelAttr == null) continue;
            if (origLabelRefId != 0
                    && labelAttr.getValueType() == com.reandroid.arsc.value.ValueType.REFERENCE
                    && labelAttr.getData() == origLabelRefId) {
                labelAttr.setValueAsString(newLabel);
                continue;
            }
            String raw = labelAttr.getValueAsString();
            if ("Telegram".equals(raw) || "@string/AppName".equals(raw)) {
                labelAttr.setValueAsString(newLabel);
            }
        }
    }

    private static void rewriteElementRecursive(ResXmlElement element, String origPkg, String newPkg) {
        String tag = element.getName();
        if (tag != null) {
            if (COMPONENT_TAGS.contains(tag)) {
                ResXmlAttribute nameAttr = element.searchAttributeByResourceId(ATTR_NAME);
                String rawName = nameAttr != null ? nameAttr.getValueAsString() : null;
                if (rawName != null && rawName.startsWith(".")) {
                    nameAttr.setValueAsString(origPkg + rawName);
                }
            }
            if ("permission".equals(tag) || "uses-permission".equals(tag)) {
                rewriteAttrPrefix(element, ATTR_NAME, origPkg, newPkg);
            }
        }

        ResXmlAttribute authAttr = element.searchAttributeByResourceId(ATTR_AUTHORITIES);
        if (authAttr != null) {
            String raw = authAttr.getValueAsString();
            if (raw != null && !raw.isEmpty()) {
                String rewritten = rewriteAuthorities(raw, origPkg, newPkg);
                if (!raw.equals(rewritten)) {
                    authAttr.setValueAsString(rewritten);
                }
            }
        }

        for (int attrId : SCOPED_STRING_ATTRS) {
            rewriteAttrPrefix(element, attrId, origPkg, newPkg);
        }

        Iterator<?> children = element.getElements();
        while (children != null && children.hasNext()) {
            Object next = children.next();
            if (next instanceof ResXmlElement child) {
                rewriteElementRecursive(child, origPkg, newPkg);
            }
        }
    }

    private static void rewriteAttrPrefix(
            ResXmlElement element, int attrId, String origPkg, String newPkg) {
        ResXmlAttribute attr = element.searchAttributeByResourceId(attrId);
        if (attr == null) return;
        String raw = attr.getValueAsString();
        if (raw == null || raw.isEmpty()) return;
        String rewritten = rewritePackagePrefix(raw, origPkg, newPkg);
        if (!raw.equals(rewritten)) {
            attr.setValueAsString(rewritten);
        }
    }

    static String rewriteAuthorities(String rawAuthorities, String origPkg, String newPkg) {
        String[] parts = rawAuthorities.split(";", -1);
        boolean changed = false;
        for (int i = 0; i < parts.length; i++) {
            String trimmed = parts[i].trim();
            String rewritten = rewritePackagePrefix(trimmed, origPkg, newPkg);
            if (!trimmed.equals(rewritten)) {
                parts[i] = rewritten;
                changed = true;
            }
        }
        return changed ? String.join(";", parts) : rawAuthorities;
    }

    static String rewritePackagePrefix(String value, String origPkg, String newPkg) {
        if (value == null || value.isEmpty() || origPkg.isEmpty() || origPkg.equals(newPkg)) {
            return value;
        }
        // Prefix-overlap guard: newPkg (e.g. *.web.clone) may start with origPkg + ".".
        if (value.equals(newPkg) || value.startsWith(newPkg + ".")) {
            return value;
        }
        if (value.equals(origPkg)) {
            return newPkg;
        }
        if (value.startsWith(origPkg + ".")) {
            return newPkg + value.substring(origPkg.length());
        }
        return value;
    }

    public static String readAppComponentFactory(byte[] manifestBytes) throws IOException {
        AndroidManifestBlock manifest = AndroidManifestBlock.load(new ByteArrayInputStream(manifestBytes));
        ResXmlElement appElement = manifest.getApplicationElement();
        if (appElement == null) return "";
        ResXmlAttribute attr = appElement.searchAttributeByResourceId(ATTR_APP_COMPONENT_FACTORY);
        if (attr == null) return "";
        String val = attr.getValueAsString();
        return val != null ? val : "";
    }
}
