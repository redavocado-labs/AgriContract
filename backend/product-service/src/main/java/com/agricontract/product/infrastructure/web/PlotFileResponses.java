package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.PlotFileContent;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

// A plot file as the contract asks (#901): the stored Content-Type, Content-Disposition with the file name,
// Cache-Control private, no-store and X-Content-Type-Options nosniff. Spring closes the stream once written.
final class PlotFileResponses {

    private PlotFileResponses() {
    }

    static ResponseEntity<InputStreamResource> file(PlotFileContent file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        if (file.contentLength() >= 0) {
            headers.setContentLength(file.contentLength());
        }
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.fileName()).build());
        headers.setCacheControl("private, no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        return ResponseEntity.ok().headers(headers).body(new InputStreamResource(file.body()));
    }
}
