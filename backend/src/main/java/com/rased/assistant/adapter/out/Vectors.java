package com.rased.assistant.adapter.out;

import com.rased.assistant.domain.ModelUnavailableException;
import tools.jackson.databind.JsonNode;

final class Vectors {

    private Vectors() {}

    /** A JSON array of numbers with exactly the configured length, else the model is misconfigured. */
    static float[] read(JsonNode array, int dimensions, JsonHttp http) {
        if (!array.isArray() || array.isEmpty()) {
            throw http.unexpected("embedding");
        }
        if (array.size() != dimensions) {
            throw new ModelUnavailableException("embedding has " + array.size() + " numbers, expected " + dimensions
                    + " (rased.assistant.embedding.dimensions)");
        }
        float[] v = new float[dimensions];
        for (int i = 0; i < dimensions; i++) {
            v[i] = (float) array.get(i).asDouble();
        }
        return v;
    }
}
