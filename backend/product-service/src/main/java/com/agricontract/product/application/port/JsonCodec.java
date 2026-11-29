package com.agricontract.product.application.port;

/** The JSON form of a response, as the web layer writes it; used to store an answer and send it again. */
public interface JsonCodec {

    String write(Object value);

    <T> T read(String json, Class<T> type);
}
