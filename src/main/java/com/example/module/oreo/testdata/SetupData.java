package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A setup payload from {@code data/setup/<name>.json}: a body sent to prepare a case, or a mocked answer.
 * {@link #request()} / {@link #response()} fail when the file has no such part; {@link #hasRequest()} /
 * {@link #hasResponse()} are for a caller to whom the part is optional. Its {@code byProduct} (composition -> request)
 * is what {@link #forProduct} merges over the request for a product. A setup of the SIT seed ({@code seed/setup/})
 * may name the dat file its trade is booked with ({@link #dat()}), its own or a product's.
 */
public final class SetupData {

    private final String name;
    private final String path;
    private final ObjectNode request;
    private final ObjectNode response;
    private final Map<String, ObjectNode> byProduct;
    private final String dat;
    private final Map<String, String> byProductDat;

    SetupData(String name, String path, ObjectNode request, ObjectNode response) {
        this(name, path, request, response, Map.of());
    }

    SetupData(String name, String path, ObjectNode request, ObjectNode response, Map<String, ObjectNode> byProduct) {
        this(name, path, request, response, byProduct, null, Map.of());
    }

    SetupData(String name, String path, ObjectNode request, ObjectNode response, Map<String, ObjectNode> byProduct,
              String dat, Map<String, String> byProductDat) {
        this.name = name;
        this.path = path;
        this.request = request == null ? null : request.deepCopy();
        this.response = response == null ? null : response.deepCopy();
        Map<String, ObjectNode> copy = new LinkedHashMap<>();
        byProduct.forEach((product, over) -> copy.put(product, over.deepCopy()));
        this.byProduct = Map.copyOf(copy);
        this.dat = dat;
        this.byProductDat = Map.copyOf(byProductDat);
    }

    /**
     * This setup data for composition {@code product} ({@code FX_TRF}): its {@code byProduct} request of that product
     * merged over the request, and the product's dat file over the setup's; this setup data itself when it has
     * neither, or when {@code product} is null.
     */
    public SetupData forProduct(String product) {
        ObjectNode over = product == null ? null : byProduct.get(product);
        String productDat = product == null ? null : byProductDat.get(product);
        if (over == null && productDat == null) return this;
        ObjectNode merged = over == null ? request : request == null ? over : JsonLayers.merge(request, over);
        return new SetupData(name, path, merged, response, Map.of(), productDat != null ? productDat : dat, Map.of());
    }

    /** This setup data with a case's own {@code basic} values over the request's; itself when the case has none. */
    public SetupData withBasic(ObjectNode basic) {
        if (basic == null) return this;
        ObjectNode merged = JsonLayers.merge(request, Json.MAPPER.createObjectNode().set("basic", basic));
        return new SetupData(name, path, merged, response, byProduct, dat, byProductDat);
    }

    /**
     * The dat file a trade of this setup is booked with, a file name of the SIT seed's {@code seed/dat/<C>/}
     * ({@code FX_TRF.dat}), or {@code null}: only the seed's setups give one, and only the seed reads it.
     */
    public String dat() { return dat; }

    public String name() { return name; }

    /** Compact JSON of the request, {@code ${date:...}} and {@code ${datetime:...}} filled in. */
    public String request() { return Json.compact(DataPlaceholders.resolve(required(request, "request"))); }

    /** Compact JSON of the response, {@code ${date:...}} and {@code ${datetime:...}} filled in. */
    public String response() { return Json.compact(DataPlaceholders.resolve(required(response, "response"))); }

    public boolean hasRequest() { return request != null; }

    public boolean hasResponse() { return response != null; }

    ObjectNode requestNode() { return request; }

    ObjectNode responseNode() { return response; }

    Map<String, ObjectNode> byProductNodes() { return byProduct; }

    Map<String, String> byProductDats() { return byProductDat; }

    /** {@code child} merged over {@code parent}: a product's request along an {@code extends} chain. */
    static ObjectNode over(ObjectNode parent, ObjectNode child) {
        return JsonLayers.merge(parent, child);
    }

    private ObjectNode required(ObjectNode part, String partName) {
        if (part == null) {
            throw new IllegalStateException("[TestData] Setup data '" + name + "' has no " + partName
                    + " (" + path + ", with its extends chain)");
        }
        return part;
    }

    @Override
    public String toString() {
        return "SetupData{" + name + ", request=" + hasRequest() + ", response=" + hasResponse() + '}';
    }
}
