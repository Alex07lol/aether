package dev.aether.fabric.mixin;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Inspect the mapped game JAR without booting Minecraft, creating a window or initializing GL. */
public final class RenderTargetsTest {
    private static final List<String> failures = new ArrayList<>();
    private static final String CLIENT = "net/minecraft/client/";
    private static final String RENDER = CLIENT + "renderer/";

    private static MethodNode method(String owner, String name, String descriptor) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = RenderTargetsTest.class.getResourceAsStream("/" + owner + ".class")) {
            if (in == null) throw new AssertionError("Missing mapped class " + owner);
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && (descriptor == null || descriptor.equals(m.desc))) return m;
        }
        throw new AssertionError("Missing hook target " + owner + "." + name + descriptor);
    }

    private static int call(MethodNode method, String owner, String name, String desc) {
        int index = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode m = (MethodInsnNode)insn;
                if (owner.equals(m.owner) && name.equals(m.name) && desc.equals(m.desc)) return index;
            }
            index++;
        }
        failures.add(method.name + " missing " + owner + "." + name + desc);
        return -1;
    }

    public static void main(String[] args) throws Exception {
        method(CLIENT + "Minecraft", "runGameLoop", "()V");
        method(RENDER + "chunk/ChunkRenderDispatcher", "updateChunkNow",
                "(Lnet/minecraft/client/renderer/chunk/RenderChunk;)Z");
        method(RENDER + "texture/TextureMap", "loadTextureAtlas",
                "(Lnet/minecraft/client/resources/IResourceManager;)V");
        MethodNode world = method(RENDER + "EntityRenderer", "renderWorldPass", "(IFJ)V");
        int viewport = call(world, RENDER + "GlStateManager", "viewport", "(IIII)V");
        int hand = call(world, RENDER + "EntityRenderer", "renderHand", "(FI)V");
        int clear = -1, i = 0;
        for (AbstractInsnNode insn : world.instructions) {
            if (insn instanceof IntInsnNode && ((IntInsnNode)insn).operand == 256) {
                AbstractInsnNode next = insn.getNext();
                if (next instanceof MethodInsnNode && "clear".equals(((MethodInsnNode)next).name)) clear = i;
            }
            i++;
        }
        if (clear <= viewport || clear >= hand) failures.add("Unexpected world viewport/depth clear/hand order");

        for (String name : new String[]{"renderModelStandardQuads","renderModelAmbientOcclusionQuads"}) {
            MethodNode quads = method(RENDER + "BlockModelRenderer", name, null);
            call(quads, RENDER + "WorldRenderer", "addVertexData", "([I)V");
            for (String arg : new String[]{"world/IBlockAccess","block/Block","util/BlockPos"}) {
                String type = "Lnet/minecraft/" + arg + ";";
                if (quads.desc.indexOf(type) < 0 || quads.desc.indexOf(type) != quads.desc.lastIndexOf(type))
                    failures.add(name + " ambiguous or absent local " + type);
            }
        }
        MethodNode gui = method(CLIENT + "gui/inventory/GuiContainer","drawScreen","(IIF)V");
        int colors = 0;
        for (AbstractInsnNode insn : gui.instructions)
            if (insn instanceof LdcInsnNode && Integer.valueOf(0x80ffffff).equals(((LdcInsnNode)insn).cst)) colors++;
        if (colors < 2) failures.add("Missing hovered-slot gradient");
        MethodNode text = method(CLIENT + "gui/FontRenderer","renderStringAtPos","(Ljava/lang/String;Z)V");
        boolean palette = false;
        for (AbstractInsnNode insn : text.instructions)
            if (insn.getOpcode() == Opcodes.GETFIELD && "colorCode".equals(((FieldInsnNode)insn).name)) palette = true;
        if (!palette) failures.add("Formatting palette is no longer read");
        if (!failures.isEmpty()) throw new AssertionError(failures);
    }
}
