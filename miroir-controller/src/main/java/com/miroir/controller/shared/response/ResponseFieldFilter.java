package com.miroir.controller.shared.response;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.PropertyWriter;
import tools.jackson.databind.ser.std.SimpleBeanPropertyFilter;
import tools.jackson.databind.ser.std.SimpleFilterProvider;

public final class ResponseFieldFilter extends SimpleBeanPropertyFilter {
    @Override
    public void serializeAsProperty(
            Object bean,
            JsonGenerator generator,
            SerializationContext context,
            PropertyWriter writer)
            throws Exception {
        if (!(bean instanceof ResponseDto dto) || dto.includes(writer.getName()))
            writer.serializeAsProperty(bean, generator, context);
    }

    public static SimpleFilterProvider provider() {
        return new SimpleFilterProvider().addFilter("responseFields", new ResponseFieldFilter());
    }
}
