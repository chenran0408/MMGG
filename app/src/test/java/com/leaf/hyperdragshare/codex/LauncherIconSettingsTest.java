package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageManager;

import org.junit.Test;
import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;

public class LauncherIconSettingsTest {
    @Test
    public void moduleSettingsResolveIndependentlyOfLauncherAlias() throws Exception {
        var manifest = DocumentBuilderFactory.newNSInstance().newDocumentBuilder()
                .parse(new File("src/main/AndroidManifest.xml"));
        var xpath = XPathFactory.newInstance().newXPath();
        String filter = "/manifest/application/activity[@*[local-name()='name']='.MainActivity'"
                + " and @*[local-name()='exported']='true']/intent-filter"
                + "[action/@*[local-name()='name']='android.intent.action.MAIN']"
                + "/category[@*[local-name()='name']='de.robv.android.xposed.category.MODULE_SETTINGS']";
        assertTrue((Boolean) xpath.evaluate(filter, manifest, XPathConstants.BOOLEAN));
    }

    @Test
    public void launcherAliasEnabledStateReflectsPackageManagerDefaults() {
        assertTrue(LauncherIconSettings.isEnabledState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT));
        assertTrue(LauncherIconSettings.isEnabledState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED));
        assertFalse(LauncherIconSettings.isEnabledState(PackageManager.COMPONENT_ENABLED_STATE_DISABLED));
        assertFalse(LauncherIconSettings.isEnabledState(PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER));
    }
}
