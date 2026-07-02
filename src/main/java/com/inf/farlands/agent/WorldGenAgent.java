package com.inf.farlands.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.AdviceAdapter;

public class WorldGenAgent {

    public static void premain(String args, Instrumentation inst) {
        inst.addTransformer(new CacheLogTransformer(), true);
        inst.addTransformer(new BoundingBoxTransformer(), true);
    }
}

class CacheLogTransformer implements ClassFileTransformer {

    @Override
    public byte[] transform(
        ClassLoader loader,
        String className,
        Class<?> classBeingRedefined,
        ProtectionDomain pd,
        byte[] buf
    ) {
        if (!"net/minecraft/util/StaticCache2D".equals(className)) return buf;
        System.err.println(
            "[InfFarlands Agent] Patching StaticCache2D.get for logging"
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
                        name.equals("get") &&
                        desc.equals("(II)Ljava/lang/Object;")
                    ) {
                        return new ContainsLogger(mv, access, name, desc);
                    }
                    return mv;
                }
            },
            0
        );
        return cw.toByteArray();
    }
}

class ContainsLogger extends AdviceAdapter {

    ContainsLogger(MethodVisitor mv, int access, String name, String desc) {
        super(Opcodes.ASM9, mv, access, name, desc);
    }

    @Override
    protected void onMethodEnter() {
        mv.visitMethodInsn(
            Opcodes.INVOKESTATIC,
            "com/mojang/logging/LogUtils",
            "getLogger",
            "()Lorg/slf4j/Logger;",
            false
        );
        mv.visitTypeInsn(Opcodes.NEW, "java/lang/StringBuilder");
        mv.visitInsn(Opcodes.DUP);
        mv.visitLdcInsn("[InfFarlands] cache.get(");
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
        mv.visitLdcInsn(") range=[");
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
        mv.visitVarInsn(Opcodes.ALOAD, 0);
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
        mv.visitLdcInsn("] size=");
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
        mv.visitVarInsn(Opcodes.ALOAD, 0);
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
