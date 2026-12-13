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

public final class Portent {

	private static final JsonMapper MAPPER = JsonMapper.builder()
			.enable(JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES)
			.enable(JsonReadFeature.ALLOW_SINGLE_QUOTES)
			.enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
			.enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
			.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.addModule(portentModule())
			.build();

	private final ObjectNode root;

	public Portent() {
		this(MAPPER.createObjectNode());
	}

	private Portent(ObjectNode root) {
		Objects.requireNonNull(root, "Backing ObjectNode cannot be null");
		this.root = root;
	}

	public static Portent parse(String jsNotation) {
		if (jsNotation == null || jsNotation.isBlank()) {
			throw new IllegalArgumentException("JS notation source cannot be blank");
		}
		try {
			JsonNode node = MAPPER.readTree(jsNotation);
			if (node instanceof ObjectNode obj) {
				return new Portent(obj);
			}
			throw new IllegalArgumentException("Root element must be a JS object");
		} catch (JacksonException e) {
			throw new IllegalArgumentException("Invalid JS notation: " + e.getOriginalMessage(), e);
		}
	}

	public static Portent from(Record record) {
		Objects.requireNonNull(record, "Record cannot be null");
		return new Portent(MAPPER.valueToTree(record));
	}

	public static Portent of(Object... keyValues) {
		if (keyValues.length % 2 != 0) {
			throw new IllegalArgumentException("Key-value pairs must be even");
		}
		var obj = new Portent();
		for (int i = 0; i < keyValues.length; i += 2) {
			obj.set(String.valueOf(keyValues[i]), keyValues[i + 1]);
		}
		return obj;
	}

	public <T extends Record> T as(Class<T> recordClass) {
		try {
			return MAPPER.treeToValue(this.root, recordClass);
		} catch (JacksonException e) {
			throw new IllegalArgumentException("Failed to project onto " + recordClass.getSimpleName(), e);
		}
	}

	public Object get(String path) {
		JsonNode current = this.root;
		for (String part : path.split("\\.")) {
			if (current == null || !current.isObject()) return null;
			current = current.get(part);
		}
		return unwrap(current);
	}

	public Portent set(String path, Object value) {
		String[] parts = path.split("\\.");
		ObjectNode current = this.root;
		for (int i = 0; i < parts.length - 1; i++) {
			JsonNode next = current.get(parts[i]);
			if (next instanceof ObjectNode obj) {
				current = obj;
			} else {
				current = current.putObject(parts[i]);
			}
		}
		current.set(parts[parts.length - 1], MAPPER.valueToTree(value));
		return this;
	}

	public Portent merge(Record record) {
		Objects.requireNonNull(record, "Record cannot be null");
		ObjectNode patch = MAPPER.valueToTree(record);
		this.root.setAll(patch);
		return this;
	}

	public Portent remove(String key) {
		this.root.remove(key);
		return this;
	}

	public String toJson() {
		return MAPPER.writeValueAsString(this.root);
	}

	public String toPrettyJson() {
		return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(this.root);
	}

	@Override
	public String toString() {
		return toJson();
	}

	public ObjectNode node() {
		return this.root;
	}

	private static Object unwrap(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) return null;
		if (node instanceof ObjectNode obj) return new Portent(obj);
		if (node instanceof ArrayNode arr) {
			var list = new ArrayList<Object>(arr.size());
			arr.forEach(e -> list.add(unwrap(e)));
			return list;
		}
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
				ctxt.writeValue(gen, value.root);
			}
		});
		module.addDeserializer(Portent.class, new StdDeserializer<>(Portent.class) {
			@Override
			public Portent deserialize(JsonParser p, DeserializationContext ctxt) {
				JsonNode node = ctxt.readTree(p);
				if (node instanceof ObjectNode obj) {
					return new Portent(obj);
				}
				return (Portent) ctxt.handleUnexpectedToken(Portent.class, p);
			}
		});
		return module;
	}
}
