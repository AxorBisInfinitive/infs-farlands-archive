package com.inf.farlands.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;

public class WorldGenAgent {

    public static void premain(String args, Instrumentation inst) {
        inst.addTransformer(new GetChunkLogger());
        inst.addTransformer(new BoundingBoxTransformer(), true);
    }
}

class GetChunkLogger implements ClassFileTransformer {

    private static final String TARGET =
        "net/minecraft/server/level/WorldGenRegion";
    private static final String DESC =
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
        System.err.println("[DEBUG] Patching getChunk for logging");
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
                    if (name.equals("getChunk") && desc.equals(DESC)) {
                        return new CacheGetLogger(mv);
                    }
                    return mv;
                }
            },
            0
        );
        return cw.toByteArray();
    }
}

class CacheGetLogger extends MethodVisitor {

    CacheGetLogger(MethodVisitor mv) {
        super(Opcodes.ASM9, mv);
    }

    @Override
    public void visitMethodInsn(
        int opcode,
        String owner,
        String name,
        String desc,
        boolean itf
    ) {
        // Look for cache.get(x, z) — INVOKEVIRTUAL StaticCache2D.get
        if (
            opcode == Opcodes.INVOKEVIRTUAL &&
            owner.equals("net/minecraft/util/StaticCache2D") &&
            name.equals("get")
        ) {
            // After cache.get, stack has: GenerationChunkHolder (or null)
            // Emit: DUP; ASTORE tmp; System.err.println("cache.get("+x+","+z+")="+holder)
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            mv.visitInsn(Opcodes.DUP);
            mv.visitVarInsn(Opcodes.ASTORE, 6);
            mv.visitFieldInsn(
                Opcodes.GETSTATIC,
                "java/lang/System",
                "err",
                "Ljava/io/PrintStream;"
            );
            mv.visitTypeInsn(Opcodes.NEW, "java/lang/StringBuilder");
            mv.visitInsn(Opcodes.DUP);
            mv.visitLdcInsn("[DEBUG] cache.get(");
            mv.visitMethodInsn(
                Opcodes.INVOKESPECIAL,
                "java/lang/StringBuilder",
                "<init>",
                "(Ljava/lang/String;)V",
                false
            );
            mv.visitVarInsn(Opcodes.ILOAD, 1);
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/lang/StringBuilder",
                "append",
                "(I)Ljava/lang/StringBuilder;",
                false
            );
            mv.visitLdcInsn(",");
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/lang/StringBuilder",
                "append",
                "(Ljava/lang/String;)Ljava/lang/StringBuilder;",
                false
            );
            mv.visitVarInsn(Opcodes.ILOAD, 2);
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/lang/StringBuilder",
                "append",
                "(I)Ljava/lang/StringBuilder;",
                false
            );
            mv.visitLdcInsn(") holder=");
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/lang/StringBuilder",
                "append",
                "(Ljava/lang/String;)Ljava/lang/StringBuilder;",
                false
            );
            mv.visitVarInsn(Opcodes.ALOAD, 6);
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/lang/StringBuilder",
                "append",
                "(Ljava/lang/Object;)Ljava/lang/StringBuilder;",
                false
            );
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/lang/StringBuilder",
                "toString",
                "()Ljava/lang/String;",
                false
            );
            mv.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "java/io/PrintStream",
                "println",
                "(Ljava/lang/String;)V",
                false
            );
            mv.visitVarInsn(Opcodes.ALOAD, 6);
            return;
        }
        super.visitMethodInsn(opcode, owner, name, desc, itf);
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
