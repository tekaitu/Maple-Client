package maple

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import static org.junit.jupiter.api.Assertions.*

class PortChainTest {
    @TempDir File root
    Map<String, String> files

    @BeforeEach void sources() {
        files = ['a/Menu.java': 'import new.name.Thing;\nThing one = open(Menu);\nend\n', 'a/Other.java': 'Things stay\n']
        write('port/port.properties', 'from=shared\n')
    }

    private void write(String path, String text) {
        File file = new File(root, path)
        file.parentFile.mkdirs()
        file.setText(text, 'UTF-8')
    }

    private void apply(boolean accept = false) { PortChain.apply(PortChain.chain(root, 'port')[0], files, accept) }

    private String refused() { return assertThrows(IllegalStateException) { apply() }.message }

    @Test void renamesWholeWordsAndDescriptors() {
        files.put('a/Mixin.java', 'target = "Lnew/name/Thing;open()V"\n')
        write('port/renames.txt', '# note\nnew.name.Thing => old.Item\nThing => Item\n')
        apply()
        assertEquals('import old.Item;\nItem one = open(Menu);\nend\n', files['a/Menu.java'])
        assertEquals('target = "Lold/Item;open()V"\n', files['a/Mixin.java'])
        assertEquals('Things stay\n', files['a/Other.java'])
    }

    @Test void renamesByPattern() {
        write('port/renames.txt', '/open\\((\\w+)\\)/ => show($1, 0)\n')
        apply()
        assertTrue(files['a/Menu.java'].contains('show(Menu, 0);'))
    }

    @Test void aRenameThatFindsNothingStopsTheBuild() {
        write('port/renames.txt', 'gone => new\n/never/ => x\n')
        String message = refused()
        assertTrue(message.contains('gone matches nothing') && message.contains('/never/ matches nothing'), message)
    }

    @Test void editsReplaceWholeLinesOnce() {
        write('port/edits/a.txt', '@@ a/Menu.java\n<<<<\nend\n====\nlast\nline\n>>>>\n')
        apply()
        assertTrue(files['a/Menu.java'].endsWith('last\nline\n'))
    }

    @Test void anEditThatNoLongerFitsStopsTheBuild() {
        write('port/edits/a.txt', '@@ a/Menu.java\n<<<<\nmoved away\n====\nx\n>>>>\n')
        assertTrue(refused().contains('a/Menu.java') || refused().contains('a.txt'))
    }

    @Test void removedFilesMustExist() {
        write('port/removed.txt', 'a/Other.java\n')
        apply()
        assertFalse(files.containsKey('a/Other.java'))
        assertTrue(refused().contains('does not exist'))
    }

    @Test void aReplacedFileIsWatched() {
        write('port/src/a/Menu.java', 'mine\n')
        write('port/src/a/New.java', 'new\n')
        Map<String, String> before = new HashMap<>(files)
        assertTrue(refused().contains('is not in replaced.txt'))
        files = new HashMap<>(before)
        apply(true)
        files = new HashMap<>(before)
        apply()
        assertEquals('mine\n', files['a/Menu.java'])
        assertEquals('new\n', files['a/New.java'])
        files = new HashMap<>(before)
        files['a/Menu.java'] += 'a fix\n'
        assertTrue(refused().contains('has changed'))
    }

    @Test void aChainStartsAtTheSharedSources() {
        write('older/port.properties', 'from=port\n')
        assertEquals(['port', 'older'], PortChain.chain(root, 'older')*.name)
        write('port/port.properties', 'from=older\n')
        assertThrows(IllegalStateException) { PortChain.chain(root, 'older') }
    }

    @Test void anEmptyNameRemovesTheText() {
        write('port/renames.txt', '/\\(Menu\\)/ =>\n')
        apply()
        assertTrue(files['a/Menu.java'].contains('open;'))
    }
}
