package com.inf.farlands.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;

public class WorldGenAgent {

    static Instrumentation inst;

    public static void premain(String args, Instrumentation instrumentation) {
        inst = instrumentation;
        inst.addTransformer(new GetChunkTransformer(), true);
        inst.addTransformer(new BoundingBoxTransformer(), true);
        inst.addTransformer(new CreateReferencesTransformer(), true);
        // Try to retransform ChunkGenerator if already loaded
        try {
            for (Class<?> c : inst.getAllLoadedClasses()) {
                if (c.getName().contains("ChunkGenerator")) {
                    inst.retransformClasses(c);
                    System.err.println(
                        "[InfFarlands Agent] Retransformed " + c.getName()
                    );
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}

class GetChunkTransformer implements ClassFileTransformer {

    private static final String TARGET =
        "net/minecraft/server/level/WorldGenRegion";
    private static final String DESC_4 =
        "(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;";

    @Override
    public byte[] transform(
        ClassLoader loader,
        String className,
        Class<?> classBeingRedefined,
        ProtectionDomain pd,
        byte[] buf
    ) {
        if (!TARGET.equals(className)) return buf;
        System.err.println(
            "[InfFarlands Agent] Patching WorldGenRegion.getChunk"
        );
        ClassReader cr = new ClassReader(buf);
        ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_FRAMES);
        cr.accept(
            new ClassVisitor(Opcodes.ASM9, cw) {
                @Override
                public MethodVisitor visitMethod(
                    int access,
                    String name,
                    String desc,
                    String sig,
                    String[] exs
                ) {
                    MethodVisitor mv = super.visitMethod(
                        access,
                        name,
                        desc,
                        sig,
                        exs
                    );
                    if (name.equals("getChunk")) {
                        if (desc.equals(DESC_4)) {
                            return new StripCrashReport(mv);
                        }
                    }
                    return mv;
                }
            },
            0
        );
        return cw.toByteArray();
    }
}

class StripCrashReport extends MethodVisitor {

    StripCrashReport(MethodVisitor mv) {
        super(Opcodes.ASM9, mv);
    }

    @Override
    public void visitCode() {
        mv.visitCode();
        mv.visitInsn(Opcodes.ACONST_NULL);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 4);
    }
}

class BoundingBoxTransformer implements ClassFileTransformer {

    @Override
    public byte[] transform(
        ClassLoader loader,
        String className,
        Class<?> classBeingRedefined,
        ProtectionDomain pd,
        byte[] buf
    ) {
        if (
            !"net/minecraft/world/level/levelgen/structure/BoundingBox".equals(
                className
            )
        ) return buf;
        System.err.println("[InfFarlands Agent] Patching BoundingBox.<init>");
        ClassReader cr = new ClassReader(buf);
        ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_FRAMES);
        cr.accept(
            new ClassVisitor(Opcodes.ASM9, cw) {
                @Override
                public MethodVisitor visitMethod(
                    int access,
                    String name,
                    String desc,
                    String sig,
                    String[] exs
                ) {
                    MethodVisitor mv = super.visitMethod(
                        access,
                        name,
                        desc,
                        sig,
                        exs
                    );
                    if (
                        name.equals("<init>") && desc.equals("(IIIIII)V")
                    ) return new BoundingBoxPatcher(mv);
                    return mv;
                }
            },
            0
        );
        return cw.toByteArray();
    }
}

class BoundingBoxPatcher extends MethodVisitor {

    BoundingBoxPatcher(MethodVisitor mv) {
        super(Opcodes.ASM9, mv);
    }

    @Override
    public void visitCode() {
        mv.visitCode();
        swap(mv, 1, 4);
        swap(mv, 2, 5);
        swap(mv, 3, 6);
    }

    private void swap(MethodVisitor mv, int a, int b) {
        mv.visitVarInsn(Opcodes.ILOAD, a);
        mv.visitVarInsn(Opcodes.ILOAD, b);
        Label skip = new Label();
        mv.visitJumpInsn(Opcodes.IF_ICMPLE, skip);
        mv.visitVarInsn(Opcodes.ILOAD, a);
        mv.visitVarInsn(Opcodes.ISTORE, 7);
        mv.visitVarInsn(Opcodes.ILOAD, b);
        mv.visitVarInsn(Opcodes.ISTORE, a);
        mv.visitVarInsn(Opcodes.ILOAD, 7);
        mv.visitVarInsn(Opcodes.ISTORE, b);
        mv.visitLabel(skip);
    }
}

class CreateReferencesTransformer implements ClassFileTransformer {

    @Override
    public byte[] transform(
        ClassLoader loader,
        String className,
        Class<?> classBeingRedefined,
        ProtectionDomain pd,
        byte[] buf
    ) {
        if (
            !"net/minecraft/world/level/chunk/ChunkGenerator".equals(className)
        ) return buf;
        System.err.println(
            "[InfFarlands Agent] Patching ChunkGenerator.createReferences"
        );
        // debug: print methods
        new ClassReader(buf).accept(
            new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(
                    int a,
                    String n,
                    String d,
                    String s,
                    String[] e
                ) {
                    System.err.println(
                        "[InfFarlands Agent] method: " + n + " " + d
                    );
                    return null;
                }
            },
            0
        );
        ClassReader cr = new ClassReader(buf);
        ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_FRAMES);
        cr.accept(
            new ClassVisitor(Opcodes.ASM9, cw) {
                @Override
                public MethodVisitor visitMethod(
                    int access,
                    String name,
                    String desc,
                    String sig,
                    String[] exs
                ) {
                    MethodVisitor mv = super.visitMethod(
                        access,
                        name,
                        desc,
                        sig,
                        exs
                    );
                    if (
                        name.equals("createReferences") &&
                        desc.equals(
                            "(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/levelgen/structure/StructureManager;Lnet/minecraft/world/level/chunk/ChunkAccess;)V"
                        )
                    ) return new NullGuardAdapter(mv);
                    return mv;
                }
            },
            0
        );
        return cw.toByteArray();
    }
}

class NullGuardAdapter extends MethodVisitor {

    NullGuardAdapter(MethodVisitor mv) {
        super(Opcodes.ASM9, mv);
    }

    @Override
    public void visitCode() {
        mv.visitCode();
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 3);
    }

    @Override
    public void visitMaxs(int maxStack, int maxLocals) {}

    @Override
    public void visitEnd() {}
}
