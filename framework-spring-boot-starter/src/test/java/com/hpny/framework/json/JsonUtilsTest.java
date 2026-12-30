package com.hpny.framework.json;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JsonUtilsTest {

    private final JsonUtils jsonUtils = new JsonUtils(new ObjectMapper());

    @Test
    void serializesAndDeserializes() {
        Person person = new Person("alice", 30);

        String json = jsonUtils.toJson(person);
        Person restored = jsonUtils.fromJson(json, Person.class);

        assertEquals("alice", restored.getName());
        assertEquals(30, restored.getAge());
    }

    @Test
    void nullIsRepresentedAsNullNotAsLiteralNullString() {
        assertNull(jsonUtils.toJson(null));
        assertNull(jsonUtils.fromJson(null, Person.class));
        assertNull(jsonUtils.fromJsonToList(null, Person.class));
        assertNull(jsonUtils.convert(null, Person.class));
    }

    @Test
    void readsJsonArrayIntoList() {
        String json = "[{\"name\":\"a\",\"age\":1},{\"name\":\"b\",\"age\":2}]";

        List<Person> people = jsonUtils.fromJsonToList(json, Person.class);

        assertEquals(2, people.size());
        assertEquals("b", people.get(1).getName());
    }

    @Test
    void convertsBetweenTypesWithoutGoingThroughString() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", "carol");
        map.put("age", 28);

        Person person = jsonUtils.convert(map, Person.class);

        assertEquals("carol", person.getName());
        assertEquals(28, person.getAge());
    }

    @Test
    void exposesTheUnderlyingMapper() {
        ObjectMapper mapper = new ObjectMapper();
        assertNotNull(new JsonUtils(mapper).getObjectMapper());
    }

    @Test
    void reportsSerializationFailure() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> jsonUtils.toJson(new ExplodingBean()));
        assertNotNull(ex.getCause());
    }

    @Test
    void reportsDeserializationFailure() {
        assertThrows(IllegalStateException.class, () -> jsonUtils.fromJson("{broken", Person.class));
    }

    @Test
    void rejectsNullType() {
        assertThrows(NullPointerException.class, () -> jsonUtils.fromJson("{}", null));
        assertThrows(NullPointerException.class, () -> jsonUtils.fromJsonToList("[]", null));
        assertThrows(NullPointerException.class, () -> jsonUtils.convert("x", null));
    }

    public static class Person {
        private String name;
        private int age;

        public Person() {
        }

        Person(String name, int age) {
            this.name = name;
            this.age = age;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public int getAge() {
            return age;
        }

        public void setAge(int age) {
            this.age = age;
        }
    }

    public static class ExplodingBean {
        public String getValue() {
            throw new IllegalStateException("boom");
        }
    }
}
