package com.inf.farlands.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.AdviceAdapter;

public class WorldGenAgent {

    public static void premain(String args, Instrumentation inst) {
        inst.addTransformer(new GetChunkLogger(), true);
        inst.addTransformer(new BoundingBoxTransformer(), true);
    }
}

class GetChunkLogger implements ClassFileTransformer {

    @Override
    public byte[] transform(
        ClassLoader loader,
        String className,
        Class<?> classBeingRedefined,
        ProtectionDomain pd,
        byte[] buf
    ) {
        if (
            !"net/minecraft/server/level/WorldGenRegion".equals(className)
        ) return buf;
        System.err.println("[InfFarlands Agent] Patching getChunk for logging");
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
                        name.equals("getChunk") &&
                        desc.equals(
                            "(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;"
                        )
                    ) {
                        return new ChunkLoggerAdapter(mv, access, name, desc);
                    }
                    return mv;
                }
            },
            0
        );
        return cw.toByteArray();
    }
}

class ChunkLoggerAdapter extends AdviceAdapter {

    ChunkLoggerAdapter(MethodVisitor mv, int access, String name, String desc) {
        super(Opcodes.ASM9, mv, access, name, desc);
    }

    @Override
    protected void onMethodEnter() {
        // Log: getChunk4(x,z) center=pos cache=[minX,minZ] sizexsizeZ
        // Build: LOGGER.warn("[IF] getChunk("+x+","+z+") c="+center+"
        //   cache=["+cache.minX+","+cache.minZ+"] "+cache.sizeX+"x"+cache.sizeZ)
        mv.visitMethodInsn(
            Opcodes.INVOKESTATIC,
            "com/mojang/logging/LogUtils",
            "getLogger",
            "()Lorg/slf4j/Logger;",
            false
        );
        mv.visitTypeInsn(Opcodes.NEW, "java/lang/StringBuilder");
        mv.visitInsn(Opcodes.DUP);
        mv.visitLdcInsn("[IF] getChunk(");
        mv.visitMethodInsn(
            Opcodes.INVOKESPECIAL,
            "java/lang/StringBuilder",
            "<init>",
            "(Ljava/lang/String;)V",
            false
        );
        // append x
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
        // append z
        mv.visitVarInsn(Opcodes.ILOAD, 2);
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(I)Ljava/lang/StringBuilder;",
            false
        );
        // ") c=" + center.getPos()
        mv.visitLdcInsn(") c=");
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(Ljava/lang/String;)Ljava/lang/StringBuilder;",
            false
        );
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/server/level/WorldGenRegion",
            "center",
            "Lnet/minecraft/world/level/chunk/ChunkAccess;"
        );
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "net/minecraft/world/level/chunk/ChunkAccess",
            "getPos",
            "()Lnet/minecraft/world/level/ChunkPos;",
            false
        );
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(Ljava/lang/Object;)Ljava/lang/StringBuilder;",
            false
        );
        // " cache=["
        mv.visitLdcInsn(" cache=[");
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(Ljava/lang/String;)Ljava/lang/StringBuilder;",
            false
        );
        // cache.minX
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/server/level/WorldGenRegion",
            "cache",
            "Lnet/minecraft/util/StaticCache2D;"
        );
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/util/StaticCache2D",
            "minX",
            "I"
        );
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
        // cache.minZ
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/server/level/WorldGenRegion",
            "cache",
            "Lnet/minecraft/util/StaticCache2D;"
        );
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/util/StaticCache2D",
            "minZ",
            "I"
        );
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(I)Ljava/lang/StringBuilder;",
            false
        );
        mv.visitLdcInsn("] ");
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(Ljava/lang/String;)Ljava/lang/StringBuilder;",
            false
        );
        // cache.sizeX
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/server/level/WorldGenRegion",
            "cache",
            "Lnet/minecraft/util/StaticCache2D;"
        );
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/util/StaticCache2D",
            "sizeX",
            "I"
        );
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(I)Ljava/lang/StringBuilder;",
            false
        );
        mv.visitLdcInsn("x");
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(Ljava/lang/String;)Ljava/lang/StringBuilder;",
            false
        );
        // cache.sizeZ
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/server/level/WorldGenRegion",
            "cache",
            "Lnet/minecraft/util/StaticCache2D;"
        );
        mv.visitFieldInsn(
            Opcodes.GETFIELD,
            "net/minecraft/util/StaticCache2D",
            "sizeZ",
            "I"
        );
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "append",
            "(I)Ljava/lang/StringBuilder;",
            false
        );
        // toString + warn
        mv.visitMethodInsn(
            Opcodes.INVOKEVIRTUAL,
            "java/lang/StringBuilder",
            "toString",
            "()Ljava/lang/String;",
            false
        );
        mv.visitMethodInsn(
            Opcodes.INVOKEINTERFACE,
            "org/slf4j/Logger",
            "warn",
            "(Ljava/lang/String;)V",
            true
        );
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
