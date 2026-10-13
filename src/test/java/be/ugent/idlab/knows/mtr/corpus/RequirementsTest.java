package be.ugent.idlab.knows.mtr.corpus;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;

class RequirementsTest {
    private static final String PREFIXES = """
            @prefix rml: <http://w3id.org/rml/> .
            @prefix d2rq: <http://www.wiwiss.fu-berlin.de/suhl/bizer/D2RQ/0.1#> .
            @prefix dcat: <http://www.w3.org/ns/dcat#> .
            @prefix td: <https://www.w3.org/2019/wot/td#> .
            @prefix hctl: <https://www.w3.org/2019/wot/hypermedia#> .
            @prefix csvw: <http://www.w3.org/ns/csvw#> .
            @prefix sd: <http://www.w3.org/ns/sparql-service-description#> .
            """;

    private static Set<String> derive(String body) {
        return Requirements.derive(PREFIXES + body);
    }

    @Test
    void aDatabaseIsKnownByItsDriverOrItsDsn() {
        assertEquals(Set.of("mysql"), derive("<#DB> d2rq:jdbcDriver \"com.mysql.cj.jdbc.Driver\" ."));
        assertEquals(Set.of("postgresql"), derive("<#DB> d2rq:jdbcDriver \"org.postgresql.Driver\" ."));
        assertEquals(Set.of("sqlserver"),
                derive("<#DB> d2rq:jdbcDriver \"com.microsoft.sqlserver.jdbc.SQLServerDriver\" ."));
        assertEquals(Set.of("postgresql"), derive("<#DB> d2rq:jdbcDSN \"jdbc:postgresql://localhost/test\" ."));
        assertEquals(Set.of(), derive("<#DB> d2rq:jdbcDSN \"$CONNECTIONDSN\" ."), "the overlay names the database");
    }

    @Test
    void anAccessUrlIsKnownByItsScheme() {
        assertEquals(Set.of("internet"), derive("<#S> dcat:downloadURL <http://w3id.org/rml/resources/x.json> ."));
        assertEquals(Set.of("internet"), derive("<#S> td:hasForm [ hctl:hasTarget \"https://example.org/x\" ] ."));
        assertEquals(Set.of("internet"), derive("<#S> csvw:url \"http://example.org/x.csv\" ."));
        assertEquals(Set.of("internet"), derive("<#S> sd:endpoint <https://dbpedia.org/sparql> ."));
        assertEquals(Set.of("kafka"), derive("<#S> td:hasForm [ hctl:hasTarget \"kafka://localhost/topic\" ] ."));
        assertEquals(Set.of("mqtt"), derive("<#S> td:hasForm [ hctl:hasTarget \"mqtt://localhost/topic\" ] ."));
        assertEquals(Set.of("websocket"), derive("<#S> td:hasForm [ hctl:hasTarget \"ws://localhost:8080/\" ] ."));
    }

    @Test
    void otherIrisAndBrokenMappingsNeedNothing() {
        assertEquals(Set.of(), derive("""
                <http://example.com/TriplesMap> rml:subjectMap [ rml:template "http://example.com/{id}" ];
                    rml:logicalSource [ rml:source [ rml:root rml:MappingDirectory; rml:path "data.csv" ] ] .
                """));
        assertEquals(Set.of(), Requirements.derive("@prefix broken"));
    }
}
