package maple

import groovy.transform.CompileStatic
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Turns the 1.21.11 sources into the sources of another Minecraft release.
 *
 * A port names the port it starts from; the first one of a chain starts from the shared 1.21.11 sources. Each step holds
 * only what changed between two neighbouring releases:
 *
 *   renames.txt   `old => new`, whole words, or nothing after the arrow; dotted names are replaced in their slashed form too (mixin targets).
 *                 `/regex/ => new` for a name that is only wrong in one kind of place; these come first
 *   edits/*.txt   exact pieces of a file and their replacement
 *   removed.txt   files that do not exist on this release (a feature that cannot work there)
 *   src/          new files, or files that differ too much for edits
 *   replaced.txt  which files src/ replaces and how they looked then, so that a later change in them is noticed
 *   resources/    the same for resources
 *   resource-removed.txt   shaders and effects that this release has no use for; a name that ends in / is a whole folder
 *   resource-renames.txt   like renames.txt, for shaders, the JSON files that name them, and fonts
 *
 * An edit whose text is not found exactly once, a rename that matches nothing and a removed file that does not exist stop
 * the build. So a change in the shared sources can never silently lose a port's difference.
 */
@CompileStatic
final class PortChain {
    static final class Step {
        final String name
        final File dir
        final Properties properties
        Step(File dir) {
            this.name = dir.name
            this.dir = dir
            this.properties = new Properties()
            new File(dir, 'port.properties').withReader('UTF-8') { Reader r -> properties.load(r) }
        }
        String get(String key) {
            String value = properties.getProperty(key)
            if (value == null || value.trim().isEmpty()) throw new IllegalStateException("${name}/port.properties lacks ${key}")
            return value.trim()
        }
    }

    /** The two sources that ports start from: 1.21.11, and 1.8.9 for the releases that still draw and name things like it. */
    static final List<String> SOURCES = ['shared', 'shared-1.8.9']

    /** From the shared sources outwards: the first step is their neighbour, the last is the wanted port. */
    static List<Step> chain(File root, String port) {
        LinkedList<Step> steps = new LinkedList<>()
        String next = port
        while (!SOURCES.contains(next)) {
            if (steps.any { Step s -> s.name == next }) throw new IllegalStateException("Ports start from each other: ${next}")
            Step step = new Step(new File(root, next))
            steps.addFirst(step)
            next = step.get('from')
        }
        return steps
    }

    /** Text files by their path below the source or resource folder. */
    static Map<String, String> read(Collection<File> roots) {
        Map<String, String> files = new TreeMap<>()
        for (File root : roots) {
            if (!root.isDirectory()) continue
            root.eachFileRecurse { File f ->
                if (f.isFile()) files.put(root.toPath().relativize(f.toPath()).toString().replace('\\', '/'), f.getText('UTF-8'))
            }
        }
        return files
    }

    /** @param accept writes down again what src/ replaces, after its files were compared with the new originals by hand */
    static void apply(Step step, Map<String, String> files, boolean accept = false) {
        List<String> problems = []
        for (String path : lines(new File(step.dir, 'removed.txt'))) {
            if (files.remove(path) == null) problems << "removed.txt: ${path} does not exist".toString()
        }
        rename(new File(step.dir, 'renames.txt'), files, problems)
        File edits = new File(step.dir, 'edits')
        if (edits.isDirectory()) {
            edits.listFiles().sort { File f -> f.name }.each { File f -> edit(f, files, problems) }
        }
        Map<String, String> own = read([new File(step.dir, 'src')])
        replaced(step, files, own.keySet(), accept, problems)
        files.putAll(own)
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Port ${step.name} no longer fits the sources it starts from:\n  ${problems.join('\n  ')}")
        }
    }

    /** A file in src/ takes the place of another one completely, so nobody would notice when that one changes. replaced.txt remembers it. */
    private static void replaced(Step step, Map<String, String> files, Set<String> own, boolean accept, List<String> problems) {
        File file = new File(step.dir, 'replaced.txt')
        Map<String, String> now = new TreeMap<>()
        for (String path : own) if (files.containsKey(path)) now.put(path, fingerprint(files.get(path)))
        if (accept) {
            if (now.isEmpty()) file.delete()
            else file.setText('# The files that src/ replaces, as they were then. Written by -PacceptReplaced.\n' + now.collect { String path, String print -> "${print} ${path}\n" }.join(''), 'UTF-8')
            return
        }
        Map<String, String> then = lines(file).collectEntries { String line -> [(line.substring(line.indexOf(' ') + 1)): line.substring(0, line.indexOf(' '))] }
        now.each { String path, String print ->
            if (then.get(path) != print) problems << "src/${path}: the file it replaces ${then.containsKey(path) ? 'has changed' : 'is not in replaced.txt'}; bring the change over, then run portSources with -PacceptReplaced".toString()
        }
        then.keySet().findAll { String path -> !now.containsKey(path) }.each { String path -> problems << "replaced.txt: ${path} replaces nothing any more".toString() }
    }

    static String fingerprint(String text) {
        return java.security.MessageDigest.getInstance('SHA-256').digest(text.getBytes('UTF-8')).encodeHex().toString().substring(0, 12)
    }

    /** Shaders, effects and fonts, with what each step of the chain changes in them. */
    static Map<String, String> resources(List<Step> steps, Collection<File> shared) {
        Map<String, String> files = effects(shared)
        for (Step step : steps) {
            List<String> problems = []
            for (String path : lines(new File(step.dir, 'resource-removed.txt'))) {
                if (!files.keySet().removeAll { String f -> path.endsWith('/') ? f.startsWith(path) : f == path }) problems << "resource-removed.txt: ${path} does not exist".toString()
            }
            rename(new File(step.dir, 'resource-renames.txt'), files, problems)
            if (!problems.isEmpty()) throw new IllegalStateException("Port ${step.name}, resources: ${problems.join('; ')}")
            files.putAll(effects([new File(step.dir, 'resources')]))
        }
        return files
    }

    static boolean isEffect(String path) { return path =~ /\/(shaders|post_effect)\/|\/font\/.*\.json$/ }

    private static Map<String, String> effects(Collection<File> roots) {
        Map<String, String> files = new TreeMap<>()
        for (File root : roots) {
            if (!root.isDirectory()) continue
            root.eachFileRecurse { File f ->
                String path = root.toPath().relativize(f.toPath()).toString().replace('\\', '/')
                if (f.isFile() && isEffect(path)) files.put(path, f.getText('UTF-8'))
            }
        }
        return files
    }

    private static List<String> lines(File file) {
        if (!file.isFile()) return []
        return file.readLines('UTF-8').collect { String l -> l.trim() }.findAll { String l -> !l.isEmpty() && !l.startsWith('#') }
    }

    static void rename(File file, Map<String, String> files, List<String> problems) {
        Map<String, String> names = new LinkedHashMap<>()
        for (String line : lines(file)) {
            if (line.endsWith(' =>')) line += ' '
            int arrow = line.indexOf(' => ')
            if (arrow < 0) { problems << "${file.name}: cannot read '${line}'".toString(); continue }
            String from = line.substring(0, arrow).trim(), to = line.substring(arrow + 4).trim()
            if (from.length() > 2 && from.startsWith('/') && from.endsWith('/')) {
                Pattern place = Pattern.compile(from.substring(1, from.length() - 1))
                boolean matched = false
                for (Map.Entry<String, String> entry : files.entrySet()) {
                    Matcher m = place.matcher(entry.value)
                    if (m.find()) { matched = true; entry.value = m.replaceAll(to) }
                }
                if (!matched) problems << "${file.name}: ${from} matches nothing".toString()
                continue
            }
            names.put(from, to)
            if (from ==~ /[a-z0-9_]+(\.\w+)+/) names.put(from.replace('.', '/'), to.replace('.', '/'))
        }
        if (names.isEmpty()) return
        // One pass over the longest names first, so the result of one rename is never renamed again.
        List<String> sorted = names.keySet().sort { String a, String b -> b.length() <=> a.length() }
        String any = sorted.collect { Pattern.quote(it) }.join('|')
        // Inside a method descriptor a class name follows an L, and other letters may come before that.
        String inDescriptor = sorted.findAll { it.contains('/') }.collect { Pattern.quote(it) }.join('|')
        Pattern pattern = Pattern.compile((inDescriptor.isEmpty() ? '' : '(?<=L)(?:' + inDescriptor + ')(?!\\w)|') + '(?<!\\w)(?:' + any + ')(?!\\w)')
        Set<String> used = new HashSet<>()
        for (Map.Entry<String, String> entry : files.entrySet()) {
            Matcher m = pattern.matcher(entry.value)
            StringBuffer out = new StringBuffer()
            while (m.find()) {
                used << m.group()
                m.appendReplacement(out, Matcher.quoteReplacement(names.get(m.group())))
            }
            m.appendTail(out)
            entry.value = out.toString()
        }
        for (String from : names.keySet()) {
            if (used.contains(from) || used.contains(from.replace('/', '.')) || used.contains(from.replace('.', '/'))) continue
            problems << "${file.name}: ${from} matches nothing".toString()
        }
    }

    /** `@@ path` opens a file; each `<<<<` old `====` new `>>>>` replaces one piece that must occur exactly once. */
    static void edit(File file, Map<String, String> files, List<String> problems) {
        String path = null
        StringBuilder before = null, after = null
        int number = 0, start = 0
        for (String line : file.readLines('UTF-8')) {
            number++
            if (line.startsWith('@@ ') && before == null) {
                path = line.substring(3).trim()
                if (!files.containsKey(path)) problems << "${file.name}:${number}: ${path} does not exist".toString()
            } else if (line == '<<<<') { before = new StringBuilder(); after = null; start = number }
            else if (line == '====' && before != null) after = new StringBuilder()
            else if (line == '>>>>' && after != null) {
                String text = files.get(path)
                String old = before.toString()
                if (text != null) {
                    int at = old.isEmpty() ? -1 : text.indexOf(old)
                    if (at < 0) problems << "${file.name}:${start}: text not found in ${path}".toString()
                    else if (text.indexOf(old, at + 1) >= 0) problems << "${file.name}:${start}: text occurs more than once in ${path}".toString()
                    else files.put(path, text.substring(0, at) + after + text.substring(at + old.length()))
                }
                before = null; after = null
            } else if (after != null) after.append(line).append('\n')
            else if (before != null) before.append(line).append('\n')
            else if (!line.trim().isEmpty() && !line.startsWith('#')) problems << "${file.name}:${number}: cannot read '${line}'".toString()
        }
        if (before != null) problems << "${file.name}:${start}: not closed".toString()
    }

    /** Writes only what changed, so the compiler can stay incremental. */
    static void write(Map<String, String> files, File out) {
        out.mkdirs()
        Set<String> kept = new HashSet<>(files.keySet())
        out.eachFileRecurse { File f ->
            if (f.isFile() && !kept.contains(out.toPath().relativize(f.toPath()).toString().replace('\\', '/'))) f.delete()
        }
        files.each { String path, String text ->
            File target = new File(out, path)
            if (!target.isFile() || target.getText('UTF-8') != text) {
                target.parentFile.mkdirs()
                target.setText(text, 'UTF-8')
            }
        }
    }
}
