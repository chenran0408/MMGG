package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.*;
import android.graphics.Rect;
import java.io.StringReader;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE)
public final class SystemUiAgentTest {
    private static JSONObject request(boolean text, boolean images) throws Exception {
        return new JSONObject().put("x", 300).put("y", 550).put("density", 3)
                .put("width", 1440).put("height", 3200)
                .put("allow_text", text).put("allow_images", images);
    }

    private static List<AccessibilityNodeSnapshot> nodes(String xml) throws Exception {
        return SystemUiAgent.parseViews(new StringReader("<hierarchy><root>" + xml
                + "</root></hierarchy>"), "com.tencent.mm");
    }

    @Test public void avatarUsesDisplayDensityWhileLargePhotosAndMessagesRemainSelectable() throws Exception {
        for (String attribute : List.of("content-desc=\"用户头像\"", "text=\"作者主页\"", "content-desc=\"关注\"",
                "resource-id=\"feed:id/user_avatar\"", "resource-id=\"feed:id/profile_photo\"")) {
            String icon = "<node class=\"android.view.View\" clickable=\"true\" " + attribute
                    + " bounds=\"[330,480][510,660]\"/>";
            for (int x : List.of(400, 300)) {
                assertEquals(attribute, "excluded_single_finger_control", RootUiAgentCapture.select(
                        request(true, true).put("x", x), "com.tencent.mm", nodes(icon)).optString("reason"));
            }
            assertEquals("no_text", RootUiAgentCapture.select(request(true, true).put("x", 290),
                    "com.tencent.mm", nodes(icon)).optString("reason"));
            String message = "<node class=\"android.widget.TextView\" text=\"独立消息\" bounds=\"[0,500][720,542]\"/>";
            assertEquals("独立消息", RootUiAgentCapture.select(request(true, true).put("y", 521),
                    "com.tencent.mm", nodes(message + icon)).getString("text"));
        }
        String photo = "<node class=\"android.widget.ImageView\" clickable=\"true\" bounds=\"[20,200][900,1200]\"/>";
        String button = "<node class=\"android.widget.ImageView\" clickable=\"true\" bounds=\"[910,480][1060,630]\"/>";
        for (int x : List.of(300, 885)) {
            assertEquals("image", RootUiAgentCapture.select(request(true, true).put("x", x),
                    "com.tencent.mm", nodes(photo + button)).getString("kind"));
        }
    }

    @Test public void videoProtectsSideGesturesButAllowsCommentAndTwoFingerImageLookup() throws Exception {
        String avatar = "<node class=\"android.widget.ImageView\" clickable=\"true\" bounds=\"[1230,480][1380,630]\"/>";
        for (String role : List.of("android.view.SurfaceView", "android.view.TextureView", "vendor.PlayerView")) {
            String video = "<node class=\"" + role + "\" bounds=\"[0,0][1440,3000]\"/>";
            for (int x : List.of(5, 720, 1200, 1300, 1438)) {
                assertEquals(role, "excluded_single_finger_control", RootUiAgentCapture.select(
                        request(true, true).put("x", x), "com.tencent.mm", nodes(video + avatar)).optString("reason"));
            }
            assertEquals("excluded_single_finger_control", RootUiAgentCapture.select(request(true, true)
                    .put("y", 3024), "com.tencent.mm", nodes(video)).optString("reason"));
            String comment = "<node class=\"android.widget.TextView\" text=\"独立评论或字幕\" bounds=\"[200,480][990,630]\"/>";
            assertEquals("独立评论或字幕", RootUiAgentCapture.select(request(true, true), "com.tencent.mm",
                    nodes(video + comment)).getString("text"));
            JSONObject two = request(true, true).put("single_finger_press", false);
            assertEquals("no_text", RootUiAgentCapture.select(two, "com.tencent.mm", nodes(video)).getString("reason"));
            assertEquals("image", RootUiAgentCapture.select(two.put("x", 1300), "com.tencent.mm",
                    nodes(video + avatar)).getString("kind"));
        }
    }

    @Test public void videoCaptionWinsExceptImmediatelyBesideAvatar() throws Exception {
        String video = "<node class=\"android.view.TextureView\" bounds=\"[0,0][1440,3000]\"/>";
        String avatar = "<node class=\"android.widget.ImageView\" clickable=\"true\" bounds=\"[1230,480][1380,630]\"/>";
        String caption = "<node class=\"android.widget.TextView\" text=\"字幕卡片\" bounds=\"[120,480][1230,630]\"/>";
        List<AccessibilityNodeSnapshot> parsed = nodes(video + caption + avatar);
        assertEquals("字幕卡片", RootUiAgentCapture.select(request(true, true).put("x", 1200),
                "com.tencent.mm", parsed).getString("text"));
        assertEquals("excluded_single_finger_control", RootUiAgentCapture.select(request(true, true)
                .put("x", 1221), "com.tencent.mm", parsed).optString("reason"));
    }

    @Test public void speedLabelUsesClickableParentFootprint() throws Exception {
        String control = "<node class=\"android.widget.FrameLayout\" clickable=\"true\" bounds=\"[330,450][560,650]\">"
                + "<node class=\"android.widget.TextView\" text=\"按住倍速播放\" bounds=\"[350,500][540,600]\"/></node>";
        assertEquals("excluded_single_finger_control", RootUiAgentCapture.select(request(true, true),
                "com.tencent.mm", nodes(control)).optString("reason"));
        assertEquals("no_text", RootUiAgentCapture.select(request(true, true).put("x", 280),
                "com.tencent.mm", nodes(control)).optString("reason"));
    }

    @Test public void rawViewMessageUsesExistingTextSelection() throws Exception {
        List<AccessibilityNodeSnapshot> parsed = nodes("<node class=\"android.widget.FrameLayout\" bounds=\"[0,0][1440,3200]\">"
                + "<node class=\"android.widget.TextView\" bounds=\"[200, 500][1200, 650]\" text=\"sample message\" long-clickable=\"true\"/>"
                + "</node>");
        assertEquals(2, parsed.size());
        assertEquals(new Rect(200, 500, 1200, 650), parsed.get(1).bounds);
        JSONObject selected = RootUiAgentCapture.select(request(true, true), "com.tencent.mm", parsed);
        assertTrue(selected.getBoolean("found"));
        assertEquals("text", selected.getString("kind"));
        assertEquals("sample message", selected.getString("text"));
        assertEquals(200, selected.getInt("left"));
        assertFalse(RootUiAgentCapture.select(request(false, true), "com.tencent.mm", parsed).getBoolean("found"));
    }

    @Test public void imageSelectionKeepsExactNodeBoundsAndTypeSwitch() throws Exception {
        List<AccessibilityNodeSnapshot> parsed = nodes("<node class=\"android.widget.ImageView\" bounds=\"[200, 500][600, 900]\" content-desc=\"图片\"/>");
        JSONObject selected = RootUiAgentCapture.select(request(true, true), "com.tencent.mm", parsed);
        assertEquals("image", selected.getString("kind"));
        assertEquals(600, selected.getInt("right"));
        assertFalse(RootUiAgentCapture.select(request(true, false), "com.tencent.mm", parsed).getBoolean("found"));
    }

    @Test public void rawBackgroundImageDoesNotReplaceSupplementedMessage() throws Exception {
        List<AccessibilityNodeSnapshot> parsed = nodes(
                "<node class=\"android.widget.ImageView\" bounds=\"[0,342][1440,2922]\"/>"
                + "<node class=\"android.widget.TextView\" bounds=\"[223,609][1231,2922]\" text=\"message\"/>");
        JSONObject selected = RootUiAgentCapture.select(request(true, true).put("x", 1000)
                .put("y", 855), "com.tencent.mm", parsed);

        assertTrue(selected.getBoolean("found"));
        assertEquals("text", selected.getString("kind"));
        assertEquals("message", selected.getString("text"));
        assertEquals(223, selected.getInt("left"));
        assertEquals(609, selected.getInt("top"));
    }

    @Test public void passwordParentProtectsDescendantsAndSiblingRemainsUsable() throws Exception {
        List<AccessibilityNodeSnapshot> parsed = nodes("<node password=\"true\" bounds=\"[200,500][600,700]\">"
                + "<node class=\"android.widget.TextView\" text=\"secret\" bounds=\"[200,500][600,700]\"/>"
                + "</node><node class=\"android.widget.TextView\" text=\"public\" bounds=\"[200,800][600,900]\"/>");
        assertTrue(parsed.get(1).password);
        assertNull(parsed.get(1).text);
        assertFalse(parsed.get(2).password);
        assertFalse(RootUiAgentCapture.select(request(true, true), "com.tencent.mm", parsed).getBoolean("found"));
        JSONObject below = request(true, true).put("y", 850);
        assertEquals("public", RootUiAgentCapture.select(below, "com.tencent.mm", parsed).getString("text"));
    }

    @Test public void nativeVoiceControlStillUsesCommonAvoidance() throws Exception {
        List<AccessibilityNodeSnapshot> parsed = nodes("<node class=\"android.widget.Button\" text=\"按住说话\" clickable=\"true\" bounds=\"[200,500][600,700]\"/>");
        assertEquals("excluded_single_finger_control", RootUiAgentCapture.select(
                request(true, true), "com.tencent.mm", parsed).getString("reason"));
    }

    @Test public void rawEditableSemanticsAndComposeProseUseSingleFingerRules() throws Exception {
        String bounds = " bounds=\"[200,500][600,700]\"/>";
        List<AccessibilityNodeSnapshot> field = nodes("<node class=\"android.view.View\" editable=\"true\"" + bounds);
        assertEquals("excluded_single_finger_control", RootUiAgentCapture.select(
                request(true, false), "com.tencent.mm", field).getString("reason"));
        assertEquals("no_text", RootUiAgentCapture.select(request(true, false).put("single_finger_press", false),
                "com.tencent.mm", field).getString("reason"));

        List<AccessibilityNodeSnapshot> article = nodes("<node class=\"android.view.View\" long-clickable=\"true\""
                + " text=\"按住说话\"" + bounds);
        assertEquals("按住说话", RootUiAgentCapture.select(request(true, false), "com.tencent.mm", article)
                .getString("text"));
    }

    @Test public void unlabeledContainerCannotBecomeAnImageOrOcrRegion() throws Exception {
        List<AccessibilityNodeSnapshot> parsed = nodes("<node class=\"android.view.ViewGroup\" bounds=\"[0,0][1440,3200]\"/>");
        assertFalse(RootUiAgentCapture.select(request(true, true), "com.tencent.mm", parsed).getBoolean("found"));
    }
}
