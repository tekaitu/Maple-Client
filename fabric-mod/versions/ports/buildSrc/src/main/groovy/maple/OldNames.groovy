package maple

import groovy.transform.CompileStatic
import java.security.MessageDigest
import java.util.regex.Matcher
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Names for Minecraft 1.9 to 1.13.2 that fit the sources written for 1.8.9.
 *
 * Legacy Fabric has two generations of names. Maple's 1.8.9 sources use the first one, which only exists for a few releases; the second one
 * covers them all, but calls many things differently. Its numbered names stay the same from release to release, and both generations know
 * 1.8.9. So what 1.8.9 already had keeps the name it has there, and only what came later is called by its second-generation name.
 */
@CompileStatic
final class OldNames {
    /**
     * The jar of {@code group:name:version:classifier} on Legacy Fabric's server, kept in {@code folder}. Gradle can't fetch it: this is needed
     * while projects are still being set up, and from the first download on Gradle lets nobody add to its list of servers, as Loom does.
     */
    static File fetch(File folder, String what) {
        List<String> p = what.split(':').toList()
        String name = p[1] + '-' + p[2] + (p.size() > 3 ? '-' + p[3] : '') + '.jar'
        File file = new File(folder, "${p[0]}/${name}")
        if (file.isFile()) return file
        String address = "https://maven.legacyfabric.net/${p[0].replace('.', '/')}/${p[1]}/${p[2]}/${name}"
        byte[] bytes = new URL(address).bytes
        String wanted = new URL(address + '.sha1').getText('UTF-8').trim().split(' ')[0]
        if (MessageDigest.getInstance('SHA-1').digest(bytes).encodeHex().toString() != wanted) throw new IOException("${address} did not arrive in one piece")
        file.parentFile.mkdirs()
        file.bytes = bytes
        return file
    }

    /** One line of a mapping file. The owner and descriptor are in the names of the first column. */
    private static final class Entry { char kind; String owner, desc, from, to }

    private static List<Entry> read(File jar) {
        List<Entry> found = []
        ZipFile zip = new ZipFile(jar)
        try {
            String owner = null
            zip.getInputStream(zip.getEntry('mappings/mappings.tiny')).eachLine('UTF-8') { String line ->
                String[] p = line.split('\t', -1)
                if (line.startsWith('c\t')) { owner = p[1]; found << new Entry(kind: 'c' as char, owner: owner, from: p[1], to: p[2]) }
                else if (line.startsWith('\tm\t') || line.startsWith('\tf\t')) found << new Entry(kind: p[1].charAt(0), owner: owner, desc: p[2], from: p[3], to: p[4])
                return
            }
        } finally { zip.close() }
        return found
    }

    private static String key(Entry e) { e.kind == ('c' as char) ? 'c ' + e.from : "${e.kind} ${e.owner} ${e.from} ${e.desc}".toString() }

    /**
     * @param firstNames  first generation, 1.8.9: numbered to readable
     * @param firstIds    first generation, 1.8.9: the game's own to numbered
     * @param secondIds   second generation, 1.8.9: the game's own to numbered
     * @param ids         second generation, the wanted release: the game's own to numbered
     * @param names       second generation, the wanted release: numbered to readable
     * @param leave       numbered names to keep, for two methods of one class that both had the same name in classes apart from each other
     * @param use         numbered names of newer methods that may share their name with an older one elsewhere, because their classes never meet
     */
    static void write(File out, File firstNames, File firstIds, File secondIds, File ids, File names, Collection<String> leave, Collection<String> use) {
        Map<String, String> readable = [:], numbered = [:], old = [:]
        read(firstNames).each { Entry e -> readable.put(e.from, e.to) }
        read(firstIds).each { Entry e -> numbered.put(key(e), e.to) }
        read(secondIds).each { Entry e ->
            String name = readable.get(numbered.get(key(e)))
            if (name != null) old.put(e.to, name)
        }
        leave.each { String id -> if (old.remove(id) == null) throw new IllegalStateException("${id} has no name to leave out") }
        Map<String, String> later = [:]
        read(names).each { Entry e -> if (!leave.contains(e.from)) later.put(e.from, e.to) }

        List<Entry> wanted = read(ids)
        Map<String, String> classes = [:]
        wanted.each { Entry e -> if (e.kind == ('c' as char)) classes.put(e.from, e.to) }
        StringBuilder text = new StringBuilder('tiny\t2\t0\tintermediary\tnamed\n')
        Set<String> usedClasses = [] as Set, used = [] as Set
        // A name of 1.8.9 comes before the same name for something newer.
        wanted.each { Entry e -> if (e.kind == ('c' as char) && old.containsKey(e.to)) usedClasses << old.get(e.to) }
        Map<String, List<Entry>> members = wanted.findAll { Entry e -> e.kind != ('c' as char) }.groupBy { Entry e -> e.owner }
        // Classes that extend each other may not call two different methods the same, so a newer one never takes the name of an older one.
        Set<String> taken = [] as Set
        wanted.each { Entry e -> if (e.kind == ('m' as char) && old.containsKey(e.to)) taken << old.get(e.to) + arguments(e.desc) }
        Map<String, String> called = [:]
        wanted.findAll { Entry e -> e.kind == ('c' as char) }.sort { Entry e -> e.to.count('$') }.each { Entry c ->
            String name = old.get(c.to)
            if (name == null) {
                name = later.getOrDefault(c.to, c.to)
                // A class within another one is named after it, whatever that one is called here.
                int within = c.to.lastIndexOf('$')
                if (within > 0) name = called.getOrDefault(c.to.substring(0, within), c.to.substring(0, within)) + name.substring(name.lastIndexOf('$'))
                if (!usedClasses.add(name)) name = c.to
            }
            called.put(c.to, name)
            text << 'c\t' << c.to << '\t' << name << '\n'
            used.clear()
            List<Entry> own = members.getOrDefault(c.from, Collections.<Entry> emptyList())
            own.each { Entry e -> if (old.containsKey(e.to)) used << e.kind.toString() + old.get(e.to) + (e.kind == ('m' as char) ? arguments(e.desc) : '') }
            own.each { Entry e ->
                String member = old.get(e.to)
                if (member == null) {
                    member = later.get(e.to)
                    if (member == null || (e.kind == ('m' as char) && !use.contains(e.to) && taken.contains(member + arguments(e.desc))) || !used.add(e.kind.toString() + member + (e.kind == ('m' as char) ? arguments(e.desc) : ''))) return
                }
                text << '\t' << e.kind << '\t' << descriptor(e.desc, classes) << '\t' << e.to << '\t' << member << '\n'
            }
        }
        out.parentFile.mkdirs()
        ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))
        try {
            // A fixed time, so that the same names always make the same file.
            ZipEntry entry = new ZipEntry('mappings/mappings.tiny')
            entry.time = 0L
            zip.putNextEntry(entry)
            zip.write(text.toString().getBytes('UTF-8'))
            zip.closeEntry()
        } finally { zip.close() }
    }

    private static String arguments(String desc) { desc.substring(0, desc.indexOf(')') + 1) }

    private static String descriptor(String desc, Map<String, String> classes) {
        Matcher m = desc =~ /L([^;]+);/
        StringBuffer done = new StringBuffer()
        while (m.find()) m.appendReplacement(done, Matcher.quoteReplacement('L' + classes.getOrDefault(m.group(1), m.group(1)) + ';'))
        m.appendTail(done)
        return done.toString()
    }
}
