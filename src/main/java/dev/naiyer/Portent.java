package dev.naiyer;

import module java.base;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

public sealed interface Portent permits Portent.Obj, Portent.Arr {

	JsonMapper MAPPER = JsonMapper.builder()
			.enable(JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES)
			.enable(JsonReadFeature.ALLOW_SINGLE_QUOTES)
			.enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
			.enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
			.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.addModule(portentModule())
			.build();

	JsonNode node();

	default String toJson() {
		return MAPPER.writeValueAsString(node());
	}

	default String toPrettyJson() {
		return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node());
	}

	static Portent parse(String jsNotation) {
		if (jsNotation == null || jsNotation.isBlank()) {
			throw new IllegalArgumentException("JS notation source cannot be blank");
		}
		try {
			return switch (MAPPER.readTree(jsNotation)) {
				case ObjectNode obj -> new Obj(obj);
				case ArrayNode arr -> new Arr(arr);
				default -> throw new IllegalArgumentException("Root element must be a JS object or array");
			};
		} catch (JacksonException e) {
			throw new IllegalArgumentException("Invalid JS notation: " + e.getOriginalMessage(), e);
		}
	}

	static Obj parseObj(String jsNotation) {
		if (parse(jsNotation) instanceof Obj obj) return obj;
		throw new IllegalArgumentException("Expected root JS object");
	}

	static Arr parseArr(String jsNotation) {
		if (parse(jsNotation) instanceof Arr arr) return arr;
		throw new IllegalArgumentException("Expected root JS array");
	}

	static Obj obj() {
		return new Obj(MAPPER.createObjectNode());
	}

	static Obj of(Object... keyValues) {
		if (keyValues.length % 2 != 0) {
			throw new IllegalArgumentException("Key-value pairs must be even");
		}
		var obj = obj();
		for (int i = 0; i < keyValues.length; i += 2) {
			obj.set(String.valueOf(keyValues[i]), keyValues[i + 1]);
		}
		return obj;
	}

	static Obj from(Record record) {
		Objects.requireNonNull(record, "Record cannot be null");
		return new Obj(MAPPER.valueToTree(record));
	}

	static Arr arr(Object... elements) {
		var arr = new Arr(MAPPER.createArrayNode());
		for (var elem : elements) arr.add(elem);
		return arr;
	}

	final class Obj implements Portent {
		private final ObjectNode root;

		private Obj(ObjectNode root) {
			this.root = Objects.requireNonNull(root, "Backing ObjectNode cannot be null");
		}

		@Override
		public ObjectNode node() {
			return this.root;
		}

		public <T> T as(Class<T> type) {
			try {
				return MAPPER.treeToValue(this.root, type);
			} catch (JacksonException e) {
				throw new IllegalArgumentException("Failed to project onto " + type.getSimpleName(), e);
			}
		}

		public <V> Map<String, V> asMap(Class<V> valueType) {
			var type = MAPPER.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, valueType);
			return MAPPER.convertValue(this.root, type);
		}

		public Object get(String path) {
			return unwrap(resolveNode(path));
		}

		public <T> List<T> getList(String path, Class<T> elementType) {
			JsonNode node = resolveNode(path);
			if (node == null || node.isNull() || node.isMissingNode()) return List.of();
			var type = MAPPER.getTypeFactory().constructCollectionType(List.class, elementType);
			return MAPPER.convertValue(node, type);
		}

		public <T> Set<T> getSet(String path, Class<T> elementType) {
			JsonNode node = resolveNode(path);
			if (node == null || node.isNull() || node.isMissingNode()) return Set.of();
			var type = MAPPER.getTypeFactory().constructCollectionType(LinkedHashSet.class, elementType);
			return MAPPER.convertValue(node, type);
		}

		public Obj set(String path, Object value) {
			String[] parts = path.split("\\.");
			ObjectNode current = this.root;
			for (int i = 0; i < parts.length - 1; i++) {
				current = current.get(parts[i]) instanceof ObjectNode next
						? next
						: current.putObject(parts[i]);
			}
			current.set(parts[parts.length - 1], MAPPER.valueToTree(value));
			return this;
		}

		public Obj merge(Record record) {
			Objects.requireNonNull(record, "Record cannot be null");
			ObjectNode patch = MAPPER.valueToTree(record);
			this.root.setAll(patch);
			return this;
		}

		public Obj remove(String key) {
			this.root.remove(key);
			return this;
		}

		private JsonNode resolveNode(String path) {
			JsonNode current = this.root;
			for (String part : path.split("\\.")) {
				if (current == null || !current.isObject()) return null;
				current = current.get(part);
			}
			return current;
		}

		@Override
		public String toString() {
			return toJson();
		}
	}

	final class Arr implements Portent {
		private final ArrayNode root;

		private Arr(ArrayNode root) {
			this.root = Objects.requireNonNull(root, "Backing ArrayNode cannot be null");
		}

		@Override
		public ArrayNode node() {
			return this.root;
		}

		public <T> List<T> asList(Class<T> elementType) {
			var type = MAPPER.getTypeFactory().constructCollectionType(List.class, elementType);
			return MAPPER.convertValue(this.root, type);
		}

		public <T> Set<T> asSet(Class<T> elementType) {
			var type = MAPPER.getTypeFactory().constructCollectionType(LinkedHashSet.class, elementType);
			return MAPPER.convertValue(this.root, type);
		}

		public Object get(int index) {
			return unwrap(this.root.get(index));
		}

		public Arr add(Object value) {
			this.root.add(MAPPER.valueToTree(value));
			return this;
		}

		public Arr set(int index, Object value) {
			this.root.set(index, MAPPER.valueToTree(value));
			return this;
		}

		public Arr remove(int index) {
			this.root.remove(index);
			return this;
		}

		public int size() {
			return this.root.size();
		}

		public boolean isEmpty() {
			return this.root.isEmpty();
		}

		@Override
		public String toString() {
			return toJson();
		}
	}

	private static Object unwrap(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) return null;
		if (node instanceof ObjectNode obj) return new Obj(obj);
		if (node instanceof ArrayNode arr) return new Arr(arr);
		if (node.isString()) return node.stringValue();
		if (node.isBoolean()) return node.booleanValue();
		if (node.isIntegralNumber()) return node.canConvertToLong() ? node.longValue() : node.bigIntegerValue();
		if (node.isFloatingPointNumber()) return node.doubleValue();
		return node;
	}

	private static SimpleModule portentModule() {
		var module = new SimpleModule("PortentModule");

		module.addSerializer(Portent.class, new StdSerializer<>(Portent.class) {
			@Override
			public void serialize(Portent value, JsonGenerator gen, SerializationContext ctxt) {
				ctxt.writeValue(gen, value.node());
			}
		});

		module.addDeserializer(Portent.class, new StdDeserializer<>(Portent.class) {
			@Override
			public Portent deserialize(JsonParser p, DeserializationContext ctxt) {
				return switch (ctxt.readTree(p)) {
					case ObjectNode obj -> new Obj(obj);
					case ArrayNode arr -> new Arr(arr);
					default -> (Portent) ctxt.handleUnexpectedToken(Portent.class, p);
				};
			}
		});

		module.addDeserializer(Obj.class, new StdDeserializer<>(Obj.class) {
			@Override
			public Obj deserialize(JsonParser p, DeserializationContext ctxt) {
				if (ctxt.readTree(p) instanceof ObjectNode obj) return new Obj(obj);
				return (Obj) ctxt.handleUnexpectedToken(Obj.class, p);
			}
		});

		module.addDeserializer(Arr.class, new StdDeserializer<>(Arr.class) {
			@Override
			public Arr deserialize(JsonParser p, DeserializationContext ctxt) {
				if (ctxt.readTree(p) instanceof ArrayNode arr) return new Arr(arr);
				return (Arr) ctxt.handleUnexpectedToken(Arr.class, p);
			}
		});

		return module;
	}
}
