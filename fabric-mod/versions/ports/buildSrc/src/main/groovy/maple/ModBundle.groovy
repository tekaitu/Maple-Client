package maple

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.transform.CompileStatic
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * The mod files of all releases as one archive for the launcher. They share most of what is in them: Core, pictures, fonts and
 * the native libraries. So the archive holds every different content once, and {@code builds.json} says which contents make up
 * which mod file. The launcher puts the file for a release together again without unpacking anything (src-tauri/src/maple_core.rs).
 */
@CompileStatic
final class ModBundle {
    /** 1980-02-01, so that the same mod files always give the same archive. */
    private static final long TIME = new GregorianCalendar(1980, Calendar.FEBRUARY, 1).timeInMillis

    /** @param mods the finished mod file of each build */
    static void write(Map<String, File> mods, File out) {
        Map<String, Integer> known = [:]
        Map<String, List<List<Object>>> builds = new LinkedHashMap<>()
        out.parentFile.mkdirs()
        out.withOutputStream { OutputStream stream ->
            ZipOutputStream zip = new ZipOutputStream(stream)
            zip.level = 9
            mods.each { String build, File mod ->
                List<List<Object>> files = []
                ZipFile from = new ZipFile(mod)
                try {
                    List<ZipEntry> entries = Collections.list(from.entries()).findAll { ZipEntry e -> !e.directory } as List<ZipEntry>
                    // Java wants the manifest first; the rest is sorted so that the order never depends on Gradle.
                    entries.sort { ZipEntry e -> (e.name == 'META-INF/MANIFEST.MF' ? '0' : '1') + e.name }
                    for (ZipEntry entry : entries) {
                        byte[] content = from.getInputStream(entry).bytes
                        String hash = MessageDigest.getInstance('SHA-256').digest(content).encodeHex().toString()
                        Integer at = known[hash]
                        if (at == null) {
                            known[hash] = at = known.size()
                            put(zip, "files/${at}", content)
                        }
                        files << ([entry.name, at] as List<Object>)
                    }
                } finally {
                    from.close()
                }
                builds[build] = files
            }
            put(zip, 'builds.json', JsonOutput.toJson(builds).getBytes('UTF-8'))
            zip.finish()
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] content) {
        ZipEntry entry = new ZipEntry(name)
        entry.time = TIME
        zip.putNextEntry(entry)
        zip.write(content)
        zip.closeEntry()
    }

    /** The builds that the list of releases names, in its order. */
    static List<String> builds(File list) {
        return releases(list).collect { Map r -> r.build as String }.unique()
    }

    @SuppressWarnings('unchecked')
    static List<Map> releases(File file) { return (new JsonSlurper().parse(file) as Map).releases as List<Map> }

    /** What is wrong with the list: a release that no port or more than one port takes, or a port that disagrees about Java or its build. */
    static List<String> problems(List<Map> releases, Map<String, Properties> ports) {
        List<String> wrong = []
        for (Map release : releases) {
            String minecraft = release.minecraft
            if (release.build == '1.8.9') continue
            List<String> takers = ports.findAll { String name, Properties p -> accepts(p.getProperty('range'), minecraft) }*.key
            if (takers != [release.build as String]) wrong << ("${minecraft} is listed for ${release.build}, but the ranges say ${takers}" as String)
            Properties port = ports[release.build as String]
            if (port != null && port.getProperty('java') != release.java as String) wrong << ("${minecraft} is listed with Java ${release.java}, its port has ${port.getProperty('java')}" as String)
        }
        (ports.keySet() - releases.collect { Map r -> r.build as String }).each { String name -> wrong << ("no release is listed for the port ${name}" as String) }
        return wrong
    }

    /** The part of Fabric's version ranges that ports use: a version, {@code >=}, {@code <=} and {@code ~}, all of which must hold. */
    static boolean accepts(String range, String version) {
        return range.trim().split(/\s+/).every { String term ->
            if (term.startsWith('>=')) return compare(version, term.substring(2)) >= 0
            if (term.startsWith('<=')) return compare(version, term.substring(2)) <= 0
            if (term.startsWith('~')) return compare(version, term.substring(1)) >= 0 && part(version, 0) == part(term.substring(1), 0) && part(version, 1) == part(term.substring(1), 1)
            return compare(version, term) == 0
        }
    }

    private static int compare(String a, String b) {
        for (int i = 0; i < 3; i++) {
            int order = part(a, i) <=> part(b, i)
            if (order != 0) return order
        }
        return 0
    }

    private static int part(String version, int index) {
        String[] parts = version.split(/\./)
        return index < parts.length ? parts[index] as int : 0
    }
}
