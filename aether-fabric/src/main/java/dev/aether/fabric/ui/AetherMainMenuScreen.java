package dev.aether.fabric.ui;

import dev.aether.fabric.account.AetherAccounts;
import dev.aether.fabric.account.AccountVault;
import dev.aether.fabric.account.MicrosoftLogin;
import dev.aether.fabric.account.SkinHeadCache;
import dev.aether.fabric.ui.MenuArt.Style;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

public class AetherMainMenuScreen extends GuiScreen {

    private static final int DESIGN_W = 860;
    private static final int DESIGN_H = 484;
    private MenuBackdrop media;
    private final WardrobePlayer avatar = new WardrobePlayer();
    private final List<Integer> icons = new ArrayList<>();
    private long opened, minute = -1;
    private String clock = "";
    private final MenuArt art = new MenuArt();
    private final List<Button> buttons = new ArrayList<>();
    private final List<Button> rows = new ArrayList<>();
    private int factor, backdrop, crest, bgW, bgH, logoW, logoH, panelHeight;
    private float k;
    private int accountX;
    private int accountY;
    private List<String> recentAccounts = new ArrayList<String>();
    private String accountLabelName;
    private String offlineName = "";
    private boolean editingOffline;
    private boolean accountOpen;
    private String accountMessage = "";
    private Thread loginWorker;

    private void cancelLogin() {
        if (loginWorker != null) loginWorker.interrupt();
        loginWorker = null;
        accountMessage = "";
    }

    private boolean microsoftPage, rememberLogin, confirmForget;
    private int savedIndex;
    private long nextRefresh;
    private List<Map.Entry<String,String>> saved = new ArrayList<>();

    private void loadSaved() {
        saved = new ArrayList<>(AccountVault.list(mc.mcDataDir).entrySet());
        if (savedIndex >= saved.size()) savedIndex = 0;
        confirmForget = false;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (loginWorker != null || mc.theWorld != null || System.currentTimeMillis() < nextRefresh) return;
        String due = AetherAccounts.dueForRefresh(mc);
        if (due == null) return;
        nextRefresh = System.currentTimeMillis() + 60000;
        if (AccountVault.list(mc.mcDataDir).containsKey(due)) microsoftLogin(due, true);
    }

    private void microsoftLogin(String method, boolean automatic) {
        if (loginWorker != null) {
            cancelLogin();
            return;
        }
        boolean device = "device".equals(method);
        boolean remember = rememberLogin || AccountVault.validId(method);
        accountMessage = device ? "Requesting code..." : "browser".equals(method) ? "Continue in browser" : "Refreshing...";
        loginWorker = new Thread(() -> {
            Thread attempt = Thread.currentThread();
            try {
                MicrosoftLogin.Profile profile = MicrosoftLogin.login(mc.mcDataDir, method, remember,
                    device ? message -> {
                        mc.addScheduledTask(() -> {
                            if (loginWorker == attempt) accountMessage = "Code  " + message.substring(7);
                        });
                        try {
                            MicrosoftLogin.openDevicePage();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    } : null);
                mc.addScheduledTask(() -> {
                    if (loginWorker != attempt || mc.currentScreen != this || mc.theWorld != null) return;
                    loginWorker = null;
                    AetherAccounts.useMicrosoft(mc, profile, remember);
                    if (!automatic) accountOpen = false;
                    accountMessage = "";
                    nextRefresh = 0;
                    loadSaved();
                    refreshAccountLabel();
                });
            } catch (Exception | LinkageError error) {
                if (!(error instanceof MicrosoftLogin.Failure)) {
                    System.err.println("[Aether/Auth] Microsoft sign-in error: " + error.getClass().getSimpleName());
                }
                String message = error instanceof MicrosoftLogin.Failure ? error.getMessage() : "Sign-in unavailable";
                mc.addScheduledTask(() -> {
                    if (loginWorker != attempt) return;
                    loginWorker = null;
                    accountMessage = message;
                });
            }
        }, "Aether Microsoft login");
        loginWorker.setDaemon(true);
        loginWorker.start();
    }

    private int px(int units) {
        return Math.round(units * k);
    }

    private int top(int units) {
        return (mc.displayHeight - px(DESIGN_H)) / 2 + px(units);
    }

    @Override
    public void initGui() {
        Appearance.init(mc.mcDataDir);
        opened=System.currentTimeMillis();
        factor = new ScaledResolution(mc).getScaleFactor();
        k = Math.min(mc.displayWidth / (float) DESIGN_W, mc.displayHeight / (float) DESIGN_H);
        if (backdrop == 0) {
            BufferedImage scene = resourceImage("mountain-night.png");
            media = new MenuBackdrop();
            media.start(mc.mcDataDir,Appearance.current,scene);
            backdrop = MenuArt.upload(scene);
            bgW = scene.getWidth();
            bgH = scene.getHeight();
        }
        int size = Math.max(1, px(88));
        if (crest == 0 || logoW != size) {
            if (crest != 0) TextureUtil.deleteTexture(crest);
            BufferedImage emblem = cropToInk(resourceImage("aether-emblem.png"));
            logoW = size;
            logoH = Math.max(1, Math.round(size * (float) emblem.getHeight() / emblem.getWidth()));
            crest = MenuArt.upload(MenuArt.reduce(emblem, logoW, logoH));
        }
        AetherAccounts.captureLauncherSession(mc);
        offlineName = AetherAccounts.currentName(mc);
        recentAccounts = AetherAccounts.recent(mc);
        refreshAccountLabel();
    }

    static BufferedImage resourceImage(String name) {
        String path = "/assets/aether/menu/" + name;
        try (InputStream stream = AetherMainMenuScreen.class.getResourceAsStream(path)) {
            if (stream != null) {
                BufferedImage image = ImageIO.read(stream);
                if (image != null) return image;
            }
        } catch (IOException ignored) {
            // Keep the title screen usable if an asset is missing from a development build.
        }
        BufferedImage fallback = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        fallback.setRGB(0, 0, name.startsWith("mountain") ? 0xff081931 : 0);
        return fallback;
    }

    static BufferedImage cropToInk(BufferedImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) < 16) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
            }
        }
        if (right < left) return image;
        int x = Math.max(0, left - 2), y = Math.max(0, top - 2);
        return image.getSubimage(x, y,
            Math.min(image.getWidth() - x, right - x + 3),
            Math.min(image.getHeight() - y, bottom - y + 3));
    }

    @Override
    public void onGuiClosed() {
        cancelLogin();
        accountOpen = editingOffline = false;
        if(media!=null) media.close();
        avatar.release();
        clearIcons();
        art.clear();
        TextureUtil.deleteTexture(backdrop);
        TextureUtil.deleteTexture(crest);
        backdrop = crest = 0;
    }

    private void clearIcons() {
        for(int id:icons) if(id!=0) TextureUtil.deleteTexture(id);
        icons.clear();
    }

    private void refreshAccountLabel() {
        accountLabelName = AetherAccounts.currentName(mc);
        buttons.clear();
        int cx = mc.displayWidth / 2, main = px(216), side = px(30), corner = px(26);
        int spacing=(Appearance.current.density-1)*4;
        buttons.add(new Button(Style.MAIN, "Singleplayer", cx-main/2, top(244), main, side,
            () -> mc.displayGuiScreen(new GuiSelectWorld(this))));
        buttons.add(new Button(Style.MAIN, "Multiplayer", cx-main/2, top(281+spacing), main, side,
            () -> mc.displayGuiScreen(new GuiMultiplayer(this))));
        Appearance a=Appearance.current;
        buttons.add(new Button(Style.MAIN, "Appearance", px(46), px(13), px(95), corner,
            () -> mc.displayGuiScreen(new AppearanceScreen(this))));
        clearIcons();
        if (!a.minimal) {
            buttons.add(new Button(Style.MAIN, "Aether Studio", cx-main/2, top(318+spacing*2), main, side,
                () -> mc.displayGuiScreen(new GuiAetherStudio(this))));
            for (net.minecraft.client.multiplayer.ServerData server : dev.aether.fabric.net.AutoReconnectState.recent()) {
                int index=icons.size(), icon=0;
                String data=server.getBase64EncodedIconData();
                if(data!=null && data.length()<131072) try {
                    BufferedImage img=ImageIO.read(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(data)));
                    if(img!=null && img.getWidth()==64 && img.getHeight()==64) icon=MenuArt.upload(img);
                } catch (IOException | IllegalArgumentException ignored) {}
                icons.add(icon);
                String label=(index==0?"Rejoin  ":"")+server.serverName+(server.pingToServer>=0?"   "+server.pingToServer+" ms":"");
                buttons.add(new Button(Style.MAIN,label,px(44),top(300+index*(31+3*a.density)),px(168),px(26),
                    () -> mc.displayGuiScreen(new net.minecraft.client.multiplayer.GuiConnecting(this,mc,server))));
            }
        }
        buttons.add(new Button(Style.MODS, "", cx-side/2-px(39), top(434), side, side,
            () -> mc.displayGuiScreen(new AetherModsScreen(this))));
        buttons.add(new Button(Style.PACKS, "", cx-side/2, top(434), side, side,
            () -> mc.displayGuiScreen(new GuiScreenResourcePacks(this))));
        buttons.add(new Button(Style.GEAR, "", cx-side/2+px(39), top(434), side, side,
            () -> mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings))));
        buttons.add(new Button(Style.CAPE, "", px(13), px(13), corner, corner,
            () -> mc.displayGuiScreen(new GuiAetherCosmetics(this))));
        int quitX = mc.displayWidth - px(13) - corner;
        buttons.add(new Button(Style.CLOSE, "", quitX, px(13), corner, corner, () -> mc.shutdown()));
        int right = quitX - px(7);
        int nameWidth = px(Math.max(94, accountLabelName.length() * 7 + 38));
        accountX = right - px(176);
        accountY = px(45);
        buttons.add(new Button(Style.ACCOUNT, accountLabelName, right-nameWidth, px(13), nameWidth, corner, () -> {
            microsoftPage = loginWorker != null;
            accountOpen = true;
            offlineName = AetherAccounts.currentName(mc);
            editingOffline = false;
            loadSaved();
        }));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (!accountLabelName.equals(AetherAccounts.currentName(mc))) refreshAccountLabel();
        int w = mc.displayWidth, h = mc.displayHeight;
        int mx = mouseX * factor, my = mouseY * factor;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.scale(1f / factor, 1f / factor, 1f);
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableAlpha();
            GlStateManager.color(1, 1, 1, 1);
            Appearance a=Appearance.current;
            BufferedImage next=media.frame;
            if(next!=null){
                if(next.getWidth()==bgW && next.getHeight()==bgH) TextureUtil.uploadTextureImageSub(backdrop,next,0,0,true,false);
                else {
                    TextureUtil.deleteTexture(backdrop);
                    backdrop=MenuArt.upload(next);
                    bgW=next.getWidth(); bgH=next.getHeight();
                }
                media.frame=null;
            }
            float cover = Math.max(w / (float) bgW, h / (float) bgH);
            int bw = Math.round(bgW * cover), bh = Math.round(bgH * cover);
            MenuArt.blit(backdrop, (w-bw)/2, (h-bh)/2, bw, bh);
            AetherTheme theme = AetherTheme.current();
            if (theme != AetherTheme.GRAPHITE) {
                drawRect(0, 0, w, h, (theme.bg & 0x00FFFFFF) | 0x88000000);
                GlStateManager.enableBlend();
                GlStateManager.color(1, 1, 1, 1);
            }
            if(!a.minimal) {
            if(a.clock){
                long now=System.currentTimeMillis()/60000;
                if(minute!=now){minute=now;clock=new java.text.SimpleDateFormat("EEE, d MMM   ·   HH:mm").format(new java.util.Date());}
                art.draw(Style.TEXT,clock,false,(w-px(170))/2,px(13),px(170),px(25),k);
            }
            for(int i=0;i<icons.size();i++) if(icons.get(i)!=0)
                MenuArt.blit(icons.get(i),px(15),top(301+i*(31+3*a.density)),px(24),px(24));
            MenuArt.blit(crest, (w-logoW)/2, top(100), logoW, logoH);
            art.draw(Style.BRAND, "AETHER", false, (w-px(200))/2, top(193), px(200), px(26), k);
            }
            for (Button button : buttons) {
                boolean hover = accountOpen ? button.style == Style.ACCOUNT : button.contains(mx, my);
                button.draw(hover);
            }
            if (!a.minimal) art.draw(Style.FOOTER, "Aether Client", false, px(6), h-px(20), px(117), px(16), k);
            if (!a.minimal) art.draw(Style.FOOTER, "Copyright Mojang AB. Do not distribute!", false,
                w-px(176), h-px(20), px(170), px(16), k);
            if (accountOpen) {
                avatar.setFace(SkinHeadCache.get(accountLabelName,mc.getSession()==null?"":mc.getSession().getPlayerID()));
                avatar.draw(mc,null,accountX-px(62),accountY+px(86),4*k,(mx-accountX)*0.035f,0);
                layoutRows();
                art.draw(Style.PANEL, "", false, accountX, accountY, px(176), panelHeight, k);
                for (Button row : rows) row.draw(row.action != null && row.contains(mx, my)
                    || row.style == Style.INPUT && editingOffline);
            }
            if (a.duration>0) {
                float t=Math.max(0,1f-(System.currentTimeMillis()-opened)/(float)a.duration);
                if(a.ease) t*=t;
                if(t>0) drawRect(0,0,w,h,((int)(t*200))<<24);
            }
        } finally {
            GlStateManager.enableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private final class Button {
        final Style style;
        final String label;
        final int x, y, w, h;
        final Runnable action;

        Button(Style style, String label, int x, int y, int w, int h, Runnable action) {
            this.style = style;
            this.label = label;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x+w && my >= y && my < y+h;
        }

        void draw(boolean hover) {
            Appearance a=Appearance.current;
            if(style==Style.MAIN && a.shadow>0) {
                int pad=px(a.softness+a.spread);
                art.draw(Style.SHADOW,"",false,x-pad,y-pad+px(2),w+2*pad,h+2*pad,k);
            }
            GlStateManager.enableBlend();
            GlStateManager.color(1,1,1,1);
            if (style == Style.ACCOUNT) {
                String uuid = mc.getSession() == null ? "" : mc.getSession().getPlayerID();
                art.drawAccount(style, label, SkinHeadCache.get(label, uuid), SkinHeadCache.version(), hover, x, y, w, h, k);
            } else {
                art.draw(style, label, hover, x, y, w, h, k);
            }
        }
    }

    private void row(Style style, String label, Runnable action) {
        rows.add(new Button(style, label, accountX + px(7), accountY + px(7 + rows.size()*23),
            px(176) - 2*px(7), px(21), action));
    }

    private void layoutRows() {
        rows.clear();
        if (loginWorker != null) {
            row(Style.HEADING, "Microsoft sign-in", null);
            if (accountMessage.startsWith("Code ")) row(Style.TEXT, "microsoft.com/devicelogin", null);
            row(Style.TEXT, accountMessage, null);
            row(Style.ROW, "Cancel", this::cancelLogin);
        } else {
            if (microsoftPage) microsoftRows();
            else offlineRows();
            if (!accountMessage.isEmpty()) row(Style.MUTED, accountMessage, null);
        }
        panelHeight = px(12 + rows.size()*23);
    }

    private void offlineRows() {
        row(Style.HEADING, "Offline username", null);
        row(Style.INPUT, offlineName + (editingOffline ? "|" : ""), () -> editingOffline = true);
        row(Style.ROW, "Use offline account", () -> switchOffline(offlineName));
        row(Style.ROW, "Microsoft accounts", () -> {
            microsoftPage = true;
            accountMessage = "";
            loadSaved();
        });
        if (!AetherAccounts.isLauncherSession(mc))
            row(Style.ROW, "Restore " + AetherAccounts.launcherName(mc), this::restoreLauncherSession);
        int count = 0;
        for (String name : recentAccounts) {
            if (name.equalsIgnoreCase(accountLabelName)) continue;
            if (count == 0) row(Style.HEADING, "Recent offline accounts", null);
            row(Style.ROW, name, () -> switchOffline(name));
            if (++count == 2) break;
        }
    }

    private void microsoftRows() {
        row(Style.HEADING, "Microsoft accounts", null);
        row(Style.ROW, "Sign in with Microsoft", () -> microsoftLogin("browser", false));
        row(Style.ROW, "Use a device code", () -> microsoftLogin("device", false));
        row(rememberLogin ? Style.ON : Style.OFF, "Remember me", () -> {
            confirmForget = false;
            rememberLogin = !rememberLogin;
        });
        if (!saved.isEmpty()) {
            Map.Entry<String,String> profile = saved.get(savedIndex);
            row(Style.ROW, "Use " + profile.getValue(), () -> microsoftLogin(profile.getKey(), false));
            if (saved.size() > 1)
                row(Style.ROW, "Next account", () -> {
                    confirmForget = false;
                    savedIndex = (savedIndex + 1) % saved.size();
                });
            row(Style.ROW, confirmForget ? "Confirm removal" : "Forget account", () -> {
                if (!confirmForget) {
                    confirmForget = true;
                    return;
                }
                try {
                    MicrosoftLogin.vault(mc.mcDataDir).forget(profile.getKey());
                    loadSaved();
                    accountMessage = "Saved login removed";
                } catch (IOException | LinkageError error) {
                    accountMessage = "Cannot forget login";
                }
            });
        }
        row(Style.ROW, "Back", () -> microsoftPage = false);
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0) return;
        int mx = mouseX * factor, my = mouseY * factor;
        if (accountOpen) {
            layoutRows();
            editingOffline = false;
            if (mx >= accountX && mx < accountX + px(176) && my >= accountY && my < accountY + panelHeight) {
                for (Button row : rows) {
                    if (row.action == null || !row.contains(mx, my)) continue;
                    accountMessage = "";
                    row.action.run();
                    return;
                }
                return;
            }
            accountOpen = false;
            cancelLogin();
            return;
        }
        for (Button button : buttons) {
            if (button.contains(mx, my)) {
                button.action.run();
                return;
            }
        }
    }

    private void switchOffline(String name) {
        cancelLogin();
        if (AetherAccounts.switchOffline(mc, name)) {
            offlineName = name;
            editingOffline = false;
            accountOpen = false;
            accountMessage = "";
            recentAccounts = AetherAccounts.recent(mc);
            refreshAccountLabel();
        } else {
            accountMessage = "3-16 letters/numbers/_";
        }
    }

    private void restoreLauncherSession() {
        cancelLogin();
        if (!AetherAccounts.restoreLauncherSession(mc)) return;
        offlineName = AetherAccounts.currentName(mc);
        editingOffline = false;
        accountOpen = false;
        accountMessage = "";
        refreshAccountLabel();
    }
    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (accountOpen) {
            if (keyCode == Keyboard.KEY_ESCAPE) {
                cancelLogin();
                accountOpen = false;
            }
            else if (editingOffline && (keyCode == Keyboard.KEY_RETURN
                || keyCode == Keyboard.KEY_NUMPADENTER))
                switchOffline(offlineName);
            else if (editingOffline && isCtrlKeyDown() && keyCode == Keyboard.KEY_A)
                offlineName = "";
            else if (editingOffline && isCtrlKeyDown() && keyCode == Keyboard.KEY_V)
                appendOfflineName(getClipboardString());
            else if (editingOffline && keyCode == Keyboard.KEY_BACK && !offlineName.isEmpty())
                offlineName = offlineName.substring(0, offlineName.length() - 1);
            else if (editingOffline && !isCtrlKeyDown())
                appendOfflineName(String.valueOf(typedChar));
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            return;
        }
        if (typedChar == 'm' || typedChar == 'M') {
            mc.displayGuiScreen(new AetherModsScreen(AetherMainMenuScreen.this));
        }
    }

    private void appendOfflineName(String input) {
        if (input == null) return;
        for (int i = 0; i < input.length() && offlineName.length() < 16; i++) {
            char ch = input.charAt(i);
            if (ch <= 127 && (Character.isLetterOrDigit(ch) || ch == '_')) offlineName += ch;
        }
    }

}
