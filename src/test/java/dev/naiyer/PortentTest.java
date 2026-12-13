package dev.naiyer;

import module java.base;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PortentTest {

	@Test
	void parsesRelaxedJsNotationWithComments() {
		var obj = Portent.parse("""
			{
				// single-line comment
				id: 42,
				name: 'Ada Lovelace',
				active: true,
				deleted: null,
				tags: ['math', "computing",],
				/* block comment */
				meta: {
					score: 98.5,
					offset: -10,
					sci: 1.5e2,
				},
			}
		""");

		assertEquals(42L, obj.get("id"));
		assertEquals("Ada Lovelace", obj.get("name"));
		assertEquals(true, obj.get("active"));
		assertNull(obj.get("deleted"));
		assertEquals(List.of("math", "computing"), obj.get("tags"));
		assertEquals(98.5, obj.get("meta.score"));
		assertEquals(-10L, obj.get("meta.offset"));
		assertEquals(150.0, obj.get("meta.sci"));
	}

	@Test
	void rejectsInvalidRootOrMalformedInput() {
		assertThrows(IllegalArgumentException.class, () -> Portent.parse("[1, 2, 3]"));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse("{ unclosed: 1"));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse(""));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse("   "));
	}

	enum Role { ADMIN, ARCHITECT }

	@Test
	void projectsOntoOnDemandRecordsWithNestedTypesEnumsAndOptionals() {
		var payload = Portent.parse("""
			{
				id: 7,
				name: 'Grace Hopper',
				roles: ['ADMIN', 'ARCHITECT'],
				profile: { active: true, score: 99.5 },
				extraIgnoredField: 'ignored'
			}
		""");

		record Profile(boolean active, double score) {}
		record User(int id, String name, List<Role> roles, Profile profile, Optional<String> email) {}

		var user = payload.as(User.class);

		assertEquals(7, user.id());
		assertEquals("Grace Hopper", user.name());
		assertEquals(List.of(Role.ADMIN, Role.ARCHITECT), user.roles());
		assertTrue(user.profile().active());
		assertEquals(99.5, user.profile().score());
		assertEquals(Optional.empty(), user.email());
	}

	@Test
	void handlesMissingFieldsPrimitiveDefaultsAndNestedPortent() {
		var payload = Portent.parse("{ meta: { region: 'us-east' } }");

		record Partial(int count, boolean flag, double ratio, String label, Portent meta) {}

		var view = payload.as(Partial.class);

		assertEquals(0, view.count());
		assertFalse(view.flag());
		assertEquals(0.0, view.ratio());
		assertNull(view.label());
		assertEquals("us-east", view.meta().get("region"));
	}

	@Test
	void supportsDotPathWritesAndAutoCreatesIntermediateObjects() {
		var obj = new Portent()
			.set("server.host", "localhost")
			.set("server.port", 8080)
			.set("server.tls.enabled", true);

		assertEquals("localhost", obj.get("server.host"));
		assertEquals(8080L, obj.get("server.port"));
		assertEquals(true, obj.get("server.tls.enabled"));

		obj.remove("server");
		assertNull(obj.get("server"));
	}

	@Test
	void mergesAndConstructsFromRecords() {
		record Base(int id, String status) {}
		record Patch(String status, String updatedBy) {}

		var obj = Portent.from(new Base(1, "draft"))
			.merge(new Patch("published", "editor"));

		assertEquals(1L, obj.get("id"));
		assertEquals("published", obj.get("status"));
		assertEquals("editor", obj.get("updatedBy"));
	}

	@Test
	void serializesCompactAndPrettyJsonWithEscaping() {
		var obj = Portent.of(
			"quote", "He said \"hi\"\nnow",
			"nested", Portent.of("ok", true)
		);

		assertEquals(
			"{\"quote\":\"He said \\\"hi\\\"\\nnow\",\"nested\":{\"ok\":true}}",
			obj.toJson()
		);

		String pretty = obj.toPrettyJson();
		assertTrue(pretty.contains("\n"));

		var reparsed = Portent.parse(pretty);
		assertEquals("He said \"hi\"\nnow", reparsed.get("quote"));
		assertEquals(true, reparsed.get("nested.ok"));
	}

	@Test
	void exposesUnderlyingJacksonObjectNode() {
		var obj = Portent.parse("{ a: 1 }");
		assertEquals(1, obj.node().get("a").intValue());
	}
}
