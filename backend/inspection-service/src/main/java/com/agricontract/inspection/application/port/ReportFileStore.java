package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.dto.StoredFile;
import java.io.InputStream;

public interface ReportFileStore {
    StoredFile storeOnBehalfOf(String actor, String key, String contentType, long length, InputStream body);
}
