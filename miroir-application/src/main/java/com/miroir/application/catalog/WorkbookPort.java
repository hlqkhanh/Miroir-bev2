package com.miroir.application.catalog;

import com.miroir.application.shared.UseCaseRequest.Upload;
import java.util.*;

public interface WorkbookPort {
    record Data(Map<String, List<Map<String, Object>>> sheets, Map<Integer, Upload> images) {}

    record Sheet(
            String name,
            List<String> columns,
            List<Map<String, Object>> rows,
            List<Integer> widths) {}

    Data read(byte[] bytes);

    byte[] write(List<Sheet> sheets);
}
