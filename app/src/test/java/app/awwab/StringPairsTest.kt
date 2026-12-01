package app.awwab

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Every gendered string must exist as a complete NAME_m / NAME_f pair. */
class StringPairsTest {

    private fun stringNames(): Set<String> {
        val file = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml")
            .map(::File).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("name").nodeValue }.toSet()
    }

    @Test
    fun everyGenderedStringHasBothForms() {
        val names = stringNames()
        val missing = names.mapNotNull { n ->
            when {
                n.endsWith("_m") && n.dropLast(2) + "_f" !in names -> n.dropLast(2) + "_f"
                n.endsWith("_f") && n.dropLast(2) + "_m" !in names -> n.dropLast(2) + "_m"
                else -> null
            }
        }
        assertTrue("Missing gendered strings: $missing", missing.isEmpty())
    }

    @Test
    fun noUnsuffixedTwinOfAGenderedString() {
        val names = stringNames()
        val twins = names.filter { it + "_m" in names || it + "_f" in names }
        assertTrue("Remove neutral duplicates of gendered strings: $twins", twins.isEmpty())
    }
}
