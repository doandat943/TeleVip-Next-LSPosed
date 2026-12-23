package com.magiii.televipnext.patcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.value.ValueType;

import org.junit.Test;

import java.io.ByteArrayInputStream;

public class ManifestPatcherTest {

    @Test
    public void swapsAppComponentFactoryAndPreservesManifestMetadata() throws Exception {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName("org.telegram.messenger.web");
        ResXmlElement app = manifest.getOrCreateApplicationElement();
        app.getOrCreateAndroidAttribute("name", 0x01010003)
                .setValueAsString("org.telegram.messenger.ApplicationLoaderImpl");
        app.getOrCreateAndroidAttribute("appComponentFactory", ManifestPatcher.ATTR_APP_COMPONENT_FACTORY)
                .setValueAsString("androidx.core.app.CoreComponentFactory");
        app.getOrCreateAndroidAttribute("extractNativeLibs", ManifestPatcher.ATTR_EXTRACT_NATIVE_LIBS)
                .setValueAsBoolean(true);
        manifest.refreshFull();

        ManifestPatcher.Result result = ManifestPatcher.patch(manifest.getBytes());
        assertEquals("org.telegram.messenger.web", result.packageName);
        assertEquals("androidx.core.app.CoreComponentFactory", result.originalAppComponentFactory);
        assertTrue(result.extractNativeLibs);

        AndroidManifestBlock reparsed = AndroidManifestBlock.load(new ByteArrayInputStream(result.patchedBytes));
        assertEquals("org.telegram.messenger.web", reparsed.getPackageName());
        assertEquals("org.telegram.messenger.ApplicationLoaderImpl", reparsed.getApplicationClassName());
        assertEquals(
                ManifestPatcher.TARGET_APP_COMPONENT_FACTORY,
                ManifestPatcher.readAppComponentFactory(result.patchedBytes));
    }

    @Test
    public void createsAppComponentFactoryWhenAbsentAndDefaultsExtractNativeLibsFalse() throws Exception {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName("com.example.minimal");
        manifest.getOrCreateApplicationElement()
                .getOrCreateAndroidAttribute("name", 0x01010003)
                .setValueAsString("com.example.App");
        manifest.refreshFull();

        ManifestPatcher.Result result = ManifestPatcher.patch(manifest.getBytes());
        assertEquals("com.example.minimal", result.packageName);
        assertEquals("", result.originalAppComponentFactory);
        assertFalse(result.extractNativeLibs);
        assertEquals(
                ManifestPatcher.TARGET_APP_COMPONENT_FACTORY,
                ManifestPatcher.readAppComponentFactory(result.patchedBytes));
    }

    @Test
    public void renamesPackagePermissionsAuthoritiesTaskAffinityAndExpandsRelativeNames() throws Exception {
        String origPkg = "org.telegram.messenger.web";
        String newPkg = "org.telegram.messenger.next";

        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName(origPkg);
        ResXmlElement root = manifest.getManifestElement();
        ResXmlElement perm = root.newElement("permission");
        perm.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME)
                .setValueAsString(origPkg + ".permission.MAPS_RECEIVE");
        ResXmlElement usesPerm = root.newElement("uses-permission");
        usesPerm.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME)
                .setValueAsString(origPkg + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");

        ResXmlElement app = manifest.getOrCreateApplicationElement();
        app.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME)
                .setValueAsString("org.telegram.messenger.ApplicationLoaderImpl");
        app.getOrCreateAndroidAttribute("appComponentFactory", ManifestPatcher.ATTR_APP_COMPONENT_FACTORY)
                .setValueAsString("androidx.core.app.CoreComponentFactory");

        ResXmlElement act = app.newElement("activity");
        act.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME).setValueAsString(".MainActivity");
        act.getOrCreateAndroidAttribute("taskAffinity", ManifestPatcher.ATTR_TASK_AFFINITY)
                .setValueAsString(origPkg + ".voip");

        ResXmlElement prov1 = app.newElement("provider");
        prov1.getOrCreateAndroidAttribute("authorities", ManifestPatcher.ATTR_AUTHORITIES)
                .setValueAsString(origPkg + ".provider;" + origPkg + ".extra_provider");

        ResXmlElement provExt = app.newElement("provider");
        provExt.getOrCreateAndroidAttribute("authorities", ManifestPatcher.ATTR_AUTHORITIES)
                .setValueAsString("androidx.car.app.connection");

        manifest.refreshFull();

        ManifestPatcher.Result result = ManifestPatcher.patch(manifest.getBytes(), newPkg);
        assertEquals(origPkg, result.originalPackageName);
        assertEquals(newPkg, result.packageName);

        AndroidManifestBlock reparsed = AndroidManifestBlock.load(new ByteArrayInputStream(result.patchedBytes));
        assertEquals(newPkg, reparsed.getPackageName());
        assertEquals("org.telegram.messenger.ApplicationLoaderImpl", reparsed.getApplicationClassName());
        assertEquals(
                newPkg + ".permission.MAPS_RECEIVE",
                reparsed.getManifestElement().listElements("permission").get(0)
                        .searchAttributeByResourceId(ManifestPatcher.ATTR_NAME).getValueAsString());
        assertEquals(
                newPkg + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
                reparsed.getManifestElement().listElements("uses-permission").get(0)
                        .searchAttributeByResourceId(ManifestPatcher.ATTR_NAME).getValueAsString());

        ResXmlElement reparsedAct = reparsed.getApplicationElement().listElements("activity").get(0);
        assertEquals(origPkg + ".MainActivity",
                reparsedAct.searchAttributeByResourceId(ManifestPatcher.ATTR_NAME).getValueAsString());
        assertEquals(newPkg + ".voip",
                reparsedAct.searchAttributeByResourceId(ManifestPatcher.ATTR_TASK_AFFINITY).getValueAsString());

        ResXmlElement reparsedProv1 = reparsed.getApplicationElement().listElements("provider").get(0);
        assertEquals(newPkg + ".provider;" + newPkg + ".extra_provider",
                reparsedProv1.searchAttributeByResourceId(ManifestPatcher.ATTR_AUTHORITIES).getValueAsString());

        ResXmlElement reparsedProvExt = reparsed.getApplicationElement().listElements("provider").get(1);
        assertEquals("androidx.car.app.connection",
                reparsedProvExt.searchAttributeByResourceId(ManifestPatcher.ATTR_AUTHORITIES).getValueAsString());

        // Overlap guard verification: re-running rewrite on already-renamed values is a no-op.
        assertEquals(newPkg + ".provider",
                ManifestPatcher.rewritePackagePrefix(newPkg + ".provider", origPkg, newPkg));
    }

    @Test
    public void rewritesApplicationAndMatchingComponentLabelsToTargetAppLabel() throws Exception {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName("org.telegram.messenger.web");
        ResXmlElement app = manifest.getOrCreateApplicationElement();
        app.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME)
                .setValueAsString("org.telegram.messenger.ApplicationLoaderImpl");
        app.getOrCreateAndroidAttribute("label", ManifestPatcher.ATTR_LABEL)
                .setValueAsString("Telegram");

        ResXmlElement alias = app.newElement("activity-alias");
        alias.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME).setValueAsString(".DefaultIcon");
        alias.getOrCreateAndroidAttribute("label", ManifestPatcher.ATTR_LABEL).setValueAsString("Telegram");

        ResXmlElement otherAct = app.newElement("activity");
        otherAct.getOrCreateAndroidAttribute("name", ManifestPatcher.ATTR_NAME).setValueAsString(".ShareActivity");
        otherAct.getOrCreateAndroidAttribute("label", ManifestPatcher.ATTR_LABEL).setValueAsString("Share");
        manifest.refreshFull();

        ManifestPatcher.Result result = ManifestPatcher.patch(
                manifest.getBytes(), "org.telegram.messenger.next", "Telegram Next");
        assertEquals("Telegram Next", result.appLabel);

        AndroidManifestBlock reparsed = AndroidManifestBlock.load(new ByteArrayInputStream(result.patchedBytes));
        ResXmlElement reparsedApp = reparsed.getApplicationElement();
        assertEquals("Telegram Next",
                reparsedApp.searchAttributeByResourceId(ManifestPatcher.ATTR_LABEL).getValueAsString());
        assertEquals("Telegram Next",
                reparsedApp.listElements("activity-alias").get(0)
                        .searchAttributeByResourceId(ManifestPatcher.ATTR_LABEL).getValueAsString());
        assertEquals("Share",
                reparsedApp.listElements("activity").get(0)
                        .searchAttributeByResourceId(ManifestPatcher.ATTR_LABEL).getValueAsString());
    }

    @Test
    public void replacesApplicationResourceReferenceLabelWithLiteralString() throws Exception {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setPackageName("org.telegram.messenger.web");
        ResXmlElement app = manifest.getOrCreateApplicationElement();
        ResXmlAttribute appLabel = app.getOrCreateAndroidAttribute("label", ManifestPatcher.ATTR_LABEL);
        appLabel.setValueType(ValueType.REFERENCE);
        appLabel.setData(0x7f0f0000);
        ResXmlElement alias = app.newElement("activity-alias");
        ResXmlAttribute aliasLabel = alias.getOrCreateAndroidAttribute("label", ManifestPatcher.ATTR_LABEL);
        aliasLabel.setValueType(ValueType.REFERENCE);
        aliasLabel.setData(0x7f0f0000);
        manifest.refreshFull();

        ManifestPatcher.Result result = ManifestPatcher.patch(
                manifest.getBytes(), "org.telegram.messenger.next", "Telegram Next");
        assertEquals("Telegram Next", result.appLabel);

        AndroidManifestBlock reparsed = AndroidManifestBlock.load(new ByteArrayInputStream(result.patchedBytes));
        ResXmlElement reparsedApp = reparsed.getApplicationElement();
        assertEquals("Telegram Next",
                reparsedApp.searchAttributeByResourceId(ManifestPatcher.ATTR_LABEL).getValueAsString());
        assertEquals("Telegram Next",
                reparsedApp.listElements("activity-alias").get(0)
                        .searchAttributeByResourceId(ManifestPatcher.ATTR_LABEL).getValueAsString());
    }
}
