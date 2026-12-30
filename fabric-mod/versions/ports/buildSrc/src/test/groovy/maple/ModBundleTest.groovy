package maple

import groovy.json.JsonSlurper
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import static org.junit.jupiter.api.Assertions.*

class ModBundleTest {
    @TempDir File root

    private File mod(String name, Map<String, String> files) {
        File file = new File(root, "${name}.jar")
        file.withOutputStream { stream ->
            ZipOutputStream zip = new ZipOutputStream(stream)
            files.each { path, text -> zip.putNextEntry(new ZipEntry(path)); zip.write(text.bytes); zip.closeEntry() }
            zip.finish()
        }
        return file
    }

    @Test void keepsEveryContentOnceAndCanRebuildEachFile() {
        def one = [('fabric.mod.json'): 'one', ('core/A.class'): 'shared', ('META-INF/MANIFEST.MF'): 'm']
        def two = [('fabric.mod.json'): 'two', ('core/A.class'): 'shared', ('copy/A.class'): 'shared', ('META-INF/MANIFEST.MF'): 'm']
        File out = new File(root, 'out/bundle.zip')
        ModBundle.write([a: mod('a', one), b: mod('b', two)], out)
        ZipFile zip = new ZipFile(out)
        assertEquals(4 + 1, zip.size(), 'one, two, shared and the manifest, and the list')
        def builds = new JsonSlurper().parse(zip.getInputStream(zip.getEntry('builds.json')))
        def read = { files -> files.collectEntries { name, at -> [name, zip.getInputStream(zip.getEntry("files/${at}")).text] } }
        assertEquals(one, read(builds.a))
        assertEquals(two, read(builds.b))
        assertEquals('META-INF/MANIFEST.MF', builds.b[0][0])
        zip.close()
        byte[] first = out.bytes
        ModBundle.write([a: mod('a', one), b: mod('b', two)], out)
        assertArrayEquals(first, out.bytes)
    }

    private static Properties port(String range, String java) {
        Properties p = new Properties()
        p.setProperty('range', range)
        p.setProperty('java', java)
        return p
    }

    @Test void theListOfReleasesHasToAgreeWithThePorts() {
        def ports = ['1.20.1': port('>=1.20 <=1.20.1', '17'), '26.4': port('~26.4', '25')]
        def list = [[minecraft: '26.4.1', build: '26.4', java: 25], [minecraft: '26.4', build: '26.4', java: 25], [minecraft: '1.20', build: '1.20.1', java: 17], [minecraft: '1.8.9', build: '1.8.9', java: 8]]
        assertEquals([], ModBundle.problems(list, ports))
        assertEquals(1, ModBundle.problems(list + [[minecraft: '1.20.2', build: '1.20.1', java: 17]], ports).size(), 'outside of the range')
        assertEquals(1, ModBundle.problems(list, ports + ['1.19': port('1.19', '17')]).size(), 'a port for nothing')
        ports['26.4'].setProperty('java', '21')
        assertEquals(2, ModBundle.problems(list, ports).size())
    }

    @Test void readsRangesAsFabricDoes() {
        assertTrue(ModBundle.accepts('~1.21.4', '1.21.11'), 'which is why a port for one release names it without ~')
        assertFalse(ModBundle.accepts('1.21.4', '1.21.11'))
        assertFalse(ModBundle.accepts('~26.1', '26.2'))
        assertTrue(ModBundle.accepts('>=1.13.1 <=1.13.2', '1.13.1'))
        assertFalse(ModBundle.accepts('>=1.13.1 <=1.13.2', '1.13'))
    }
}
