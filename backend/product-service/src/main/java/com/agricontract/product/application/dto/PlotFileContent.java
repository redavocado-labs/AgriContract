package com.agricontract.product.application.dto;

import java.io.InputStream;

/** The bytes of one READY plot file; the controller streams body and closes it (#901). */
public record PlotFileContent(String fileName, String contentType, long contentLength, InputStream body) {
}
