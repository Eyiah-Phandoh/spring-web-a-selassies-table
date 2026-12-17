package com.selassies.table.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Reads only real JSON integers. By default 2.7 is cut to 2 and "3" is read as 3. These are applied
 * field by field because the application-wide setting would also change the older routes.
 */
final class WholeNumber {

    private WholeNumber() {
    }

    static class AsInteger extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            return parser.hasToken(JsonToken.VALUE_NUMBER_INT)
                    ? parser.getIntValue()
                    : (Integer) context.handleUnexpectedToken(Integer.class, parser);
        }
    }

    static class AsLong extends ValueDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) {
            return parser.hasToken(JsonToken.VALUE_NUMBER_INT)
                    ? parser.getLongValue()
                    : (Long) context.handleUnexpectedToken(Long.class, parser);
        }
    }
}
