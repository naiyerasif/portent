package dev.naiyer;

import module java.base;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PortentTest {

	@Test
	void parsesRelaxedJsObjectWithComments() {
		var obj = Portent.parseObj("""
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
		assertEquals(List.of("math", "computing"), obj.getList("tags", String.class));
		assertInstanceOf(Portent.Arr.class, obj.get("tags"));
		assertEquals(98.5, obj.get("meta.score"));
		assertEquals(-10L, obj.get("meta.offset"));
		assertEquals(150.0, obj.get("meta.sci"));
	}

	@Test
	void parsesTopLevelArrayAndSupportsExhaustiveSwitch() {
		record Item(int id, String label) {}

		Portent parsed = Portent.parse("[{ id: 1, label: 'alpha' }, { id: 2, label: 'beta' }]");

		int count = switch (parsed) {
			case Portent.Obj _ -> fail("Expected array");
			case Portent.Arr arr -> arr.asList(Item.class).size();
		};
		assertEquals(2, count);

		var arr = Portent.parseArr("['a', 'b', 'a']");
		assertEquals(3, arr.size());
		assertEquals(Set.of("a", "b"), arr.asSet(String.class));
	}

	@Test
	void rejectsInvalidRootOrMalformedInput() {
		assertThrows(IllegalArgumentException.class, () -> Portent.parseObj("[1, 2, 3]"));
		assertThrows(IllegalArgumentException.class, () -> Portent.parseArr("{ a: 1 }"));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse("42"));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse("{ unclosed: 1"));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse(""));
		assertThrows(IllegalArgumentException.class, () -> Portent.parse("   "));
	}

	enum Role { ADMIN, ARCHITECT }

	@Test
	void projectsOntoOnDemandRecordsWithNestedTypesEnumsAndOptionals() {
		var payload = Portent.parseObj("""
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
		assertEquals(Set.of(Role.ADMIN, Role.ARCHITECT), payload.getSet("roles", Role.class));
	}

	@Test
	void handlesMissingFieldsPrimitiveDefaultsAndNestedPortentTypes() {
		var payload = Portent.parseObj("{ meta: { region: 'us-east' }, items: [10, 20] }");

		record Envelope(int count, boolean flag, double ratio, String label, Portent.Obj meta, Portent.Arr items) {}

		var view = payload.as(Envelope.class);

		assertEquals(0, view.count());
		assertFalse(view.flag());
		assertEquals(0.0, view.ratio());
		assertNull(view.label());
		assertEquals("us-east", view.meta().get("region"));
		assertEquals(List.of(10, 20), view.items().asList(Integer.class));
	}

	@Test
	void convertsObjectToTypedMap() {
		var limits = Portent.parseObj("{ read: 100, write: 50 }").asMap(Integer.class);
		assertEquals(Map.of("read", 100, "write", 50), limits);
	}

	@Test
	void supportsDotPathWritesAndAutoCreatesIntermediateObjects() {
		var obj = Portent.obj()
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
	void supportsArrayMutations() {
		var arr = Portent.arr("first", "second")
			.add("third")
			.set(1, "updated")
			.remove(0);

		assertFalse(arr.isEmpty());
		assertEquals(2, arr.size());
		assertEquals("updated", arr.get(0));
		assertEquals("third", arr.get(1));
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
			"nested", Portent.of("ok", true),
			"nums", Portent.arr(1, 2)
		);

		assertEquals(
			"{\"quote\":\"He said \\\"hi\\\"\\nnow\",\"nested\":{\"ok\":true},\"nums\":[1,2]}",
			obj.toJson()
		);

		String pretty = obj.toPrettyJson();
		assertTrue(pretty.contains("\n"));

		var reparsed = Portent.parseObj(pretty);
		assertEquals("He said \"hi\"\nnow", reparsed.get("quote"));
		assertEquals(true, reparsed.get("nested.ok"));
		assertEquals(List.of(1, 2), reparsed.getList("nums", Integer.class));
	}

	@Test
	void exposesUnderlyingJacksonNodes() {
		var obj = Portent.parseObj("{ a: 1 }");
		var arr = Portent.parseArr("[10, 20]");

		assertEquals(1, obj.node().get("a").intValue());
		assertEquals(20, arr.node().get(1).intValue());
	}
}
