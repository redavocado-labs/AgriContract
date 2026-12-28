package com.agricontract.inspection.application.readmodel;

public record ReportFileDownload(String fileId, String contentType, byte[] bytes) {}
