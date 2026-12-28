package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.dto.FileContent;

public interface ReportFileDownloads {
    FileContent read(String fileId);
}
