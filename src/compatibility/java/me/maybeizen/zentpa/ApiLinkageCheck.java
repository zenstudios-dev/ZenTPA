package me.maybeizen.zentpa;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/** Resolves the release JAR's actual API member references against a target dependency graph. */
public final class ApiLinkageCheck {
  record ApiClass(
      boolean isInterface, List<String> parents, Set<String> methods, Set<String> fields) {}

  static final Map<String, ApiClass> classes = new HashMap<>();
  static final List<String> errors = new ArrayList<>();

  public static void main(String[] args) throws Exception {
    Path plugin = Path.of(args[0]);
    for (int i = 1; i < args.length; i++) index(Path.of(args[i]));
    index(plugin);
    try (ZipFile jar = new ZipFile(plugin.toFile())) {
      for (var entry : Collections.list(jar.entries())) {
        if (!entry.getName().startsWith("me/maybeizen/") || !entry.getName().endsWith(".class"))
          continue;
        new ClassReader(jar.getInputStream(entry))
            .accept(
                new ClassVisitor(Opcodes.ASM9) {
                  @Override
                  public MethodVisitor visitMethod(
                      int access,
                      String name,
                      String descriptor,
                      String signature,
                      String[] exceptions) {
                    return new MethodVisitor(Opcodes.ASM9) {
                      @Override
                      public void visitMethodInsn(
                          int opcode,
                          String owner,
                          String member,
                          String desc,
                          boolean isInterface) {
                        if (!checked(owner)) return;
                        ApiClass type = classes.get(owner);
                        if (type == null || !resolve(owner, member + desc, true, new HashSet<>())) {
                          errors.add(
                              entry.getName() + ": missing method " + owner + "." + member + desc);
                        } else if (type.isInterface != isInterface) {
                          errors.add(
                              entry.getName()
                                  + ": class/interface changed for "
                                  + owner
                                  + "."
                                  + member);
                        }
                      }

                      @Override
                      public void visitFieldInsn(
                          int opcode, String owner, String member, String desc) {
                        if (checked(owner)
                            && !resolve(owner, member + desc, false, new HashSet<>())) {
                          errors.add(
                              entry.getName() + ": missing field " + owner + "." + member + desc);
                        }
                      }
                    };
                  }
                },
                ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
      }
    }
    if (!errors.isEmpty())
      throw new IllegalStateException(String.join("\n", new TreeSet<>(errors)));
    System.out.println(
        "Release JAR API linkage verified against " + (args.length - 1) + " dependency JARs.");
  }

  static boolean checked(String owner) {
    return owner.startsWith("org/bukkit/")
        || owner.startsWith("io/papermc/paper/")
        || owner.startsWith("com/destroystokyo/paper/")
        || owner.startsWith("net/kyori/");
  }

  static boolean resolve(String owner, String member, boolean method, Set<String> visited) {
    if (!visited.add(owner)) return false;
    ApiClass type = classes.get(owner);
    if (type == null && owner.startsWith("java/")) {
      try {
        Class<?> jdk = Class.forName(owner.replace('/', '.'));
        Set<String> methods = new HashSet<>(), fields = new HashSet<>();
        for (var methodInfo : jdk.getDeclaredMethods())
          methods.add(methodInfo.getName() + Type.getMethodDescriptor(methodInfo));
        for (var field : jdk.getDeclaredFields())
          fields.add(field.getName() + Type.getDescriptor(field.getType()));
        List<String> parents = new ArrayList<>();
        for (Class<?> parent : jdk.getInterfaces()) parents.add(Type.getInternalName(parent));
        if (jdk.getSuperclass() != null) parents.add(Type.getInternalName(jdk.getSuperclass()));
        type = new ApiClass(jdk.isInterface(), parents, methods, fields);
        classes.put(owner, type);
      } catch (ClassNotFoundException ignored) {
      }
    }
    if (type == null) return false;
    if ((method ? type.methods : type.fields).contains(member)) return true;
    for (String parent : type.parents) if (resolve(parent, member, method, visited)) return true;
    return false;
  }

  static void index(Path path) throws Exception {
    if (!path.toString().endsWith(".jar")) return;
    try (ZipFile jar = new ZipFile(path.toFile())) {
      for (var entry : Collections.list(jar.entries())) {
        if (!entry.getName().endsWith(".class") || entry.getName().startsWith("META-INF/"))
          continue;
        new ClassReader(jar.getInputStream(entry))
            .accept(
                new ClassVisitor(Opcodes.ASM9) {
                  String name;
                  boolean isInterface;
                  List<String> parents;
                  Set<String> methods = new HashSet<>(), fields = new HashSet<>();

                  @Override
                  public void visit(
                      int version,
                      int access,
                      String name,
                      String signature,
                      String superclass,
                      String[] interfaces) {
                    this.name = name;
                    isInterface = (access & Opcodes.ACC_INTERFACE) != 0;
                    parents = new ArrayList<>(Arrays.asList(interfaces));
                    if (superclass != null) parents.add(superclass);
                  }

                  @Override
                  public MethodVisitor visitMethod(
                      int access, String name, String desc, String sig, String[] exceptions) {
                    methods.add(name + desc);
                    return null;
                  }

                  @Override
                  public FieldVisitor visitField(
                      int access, String name, String desc, String sig, Object value) {
                    fields.add(name + desc);
                    return null;
                  }

                  @Override
                  public void visitEnd() {
                    classes.put(name, new ApiClass(isInterface, parents, methods, fields));
                  }
                },
                ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
      }
    }
  }
}
