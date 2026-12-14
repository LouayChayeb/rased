package com.rased.lists.domain;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Streams a large XML file and hands over one small tree per record element (for example each
 * {@code <sdnEntry>}), so a 20 MB list never sits in memory as one big document.
 *
 * <p>Security: DTDs and external entities are disabled, which blocks XXE attacks (a malicious file
 * that makes the parser read local files or call URLs). Namespaces are ignored: only local element
 * names are used, because OFAC changes its namespace URL from time to time.
 */
final class XmlRecords {

    private XmlRecords() {}

    /** A light, read-only XML element: name, trimmed text, children. */
    record Node(String name, String text, List<Node> children) {

        /** Text of the first direct child with this name, if it has non-blank text. */
        Optional<String> text(String childName) {
            return child(childName).map(Node::text).filter(t -> !t.isBlank());
        }

        Optional<Node> child(String childName) {
            return children.stream().filter(c -> c.name.equals(childName)).findFirst();
        }

        List<Node> children(String childName) {
            return children.stream().filter(c -> c.name.equals(childName)).toList();
        }

        /** All descendants with this name, at any depth. */
        List<Node> descendants(String descendantName) {
            var out = new ArrayList<Node>();
            for (Node c : children) {
                if (c.name.equals(descendantName)) {
                    out.add(c);
                }
                out.addAll(c.descendants(descendantName));
            }
            return out;
        }
    }

    static void forEach(byte[] file, Set<String> recordNames, Consumer<Node> consumer) {
        XMLStreamReader reader = null;
        try {
            reader = factory().createXMLStreamReader(new ByteArrayInputStream(file));
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT && recordNames.contains(reader.getLocalName())) {
                    consumer.accept(readElement(reader));
                }
            }
        } catch (XMLStreamException e) {
            throw new ListParseException("malformed XML", e);
        } finally {
            close(reader);
        }
    }

    private static Node readElement(XMLStreamReader reader) throws XMLStreamException {
        String name = reader.getLocalName();
        var text = new StringBuilder();
        var children = new ArrayList<Node>();
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                children.add(readElement(reader));
            } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                text.append(reader.getText());
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
        }
        return new Node(name, text.toString().strip(), List.copyOf(children));
    }

    private static XMLInputFactory factory() {
        XMLInputFactory f = XMLInputFactory.newDefaultFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        f.setProperty(XMLInputFactory.IS_COALESCING, true);
        return f;
    }

    private static void close(XMLStreamReader reader) {
        if (reader == null) {
            return;
        }
        try {
            reader.close();
        } catch (XMLStreamException e) {
            // Closing a fully read in-memory stream cannot lose data; nothing to recover.
            return;
        }
    }
}
