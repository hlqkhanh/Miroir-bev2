package com.miroir.infrastructure.catalog;

import com.miroir.application.catalog.WorkbookPort;
import com.miroir.application.shared.*;
import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;

public final class PoiWorkbookAdapter implements WorkbookPort {
    @Override
    public Data read(byte[] bytes) {
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Map<String, List<Map<String, Object>>> sheets = new LinkedHashMap<>();
            Map<Integer, UseCaseRequest.Upload> images = new HashMap<>();
            var formatter = new DataFormatter(Locale.US);
            formatter.setUseCachedValuesForFormulaCells(true);
            for (var sheet : workbook) {
                List<Map<String, Object>> rows = new ArrayList<>();
                var header = sheet.getRow(sheet.getFirstRowNum());
                if (header != null) {
                    int columns = header.getLastCellNum();
                    List<String> headers = new ArrayList<>();
                    Map<String, Integer> seen = new HashMap<>();
                    for (int c = 0; c < columns; c++) {
                        String name = formatter.formatCellValue(header.getCell(c));
                        if (name.isEmpty()) name = "__EMPTY";
                        int duplicate = seen.getOrDefault(name, 0);
                        seen.put(name, duplicate + 1);
                        headers.add(duplicate == 0 ? name : name + "_" + duplicate);
                    }
                    for (int r = header.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                        var row = sheet.getRow(r);
                        if (row == null) continue;
                        Map<String, Object> data = new LinkedHashMap<>();
                        boolean nonempty = false;
                        for (int c = 0; c < headers.size(); c++) {
                            String value = formatter.formatCellValue(row.getCell(c));
                            data.put(headers.get(c), value);
                            if (!value.isEmpty()) nonempty = true;
                        }
                        if (nonempty) rows.add(data);
                    }
                }
                sheets.put(sheet.getSheetName(), rows);
            }
            XSSFSheet imageSheet = workbook.getSheet("Products");
            if (imageSheet == null && workbook.getNumberOfSheets() > 0)
                imageSheet = workbook.getSheetAt(0);
            if (imageSheet != null) {
                var drawing = imageSheet.getDrawingPatriarch();
                Map<Integer, Integer> columns = new HashMap<>();
                if (drawing != null)
                    for (var shape : drawing.getShapes())
                        if (shape instanceof XSSFPicture picture
                                && picture.getAnchor() instanceof XSSFClientAnchor anchor) {
                            int row = anchor.getRow1() + 1, col = anchor.getCol1();
                            if (!columns.containsKey(row) || col > columns.get(row)) {
                                var data = picture.getPictureData();
                                images.put(
                                        row,
                                        new UseCaseRequest.Upload(
                                                "image",
                                                "embedded-"
                                                        + row
                                                        + "."
                                                        + data.suggestFileExtension(),
                                                data.getMimeType(),
                                                data.getData()));
                                columns.put(row, col);
                            }
                        }
            }
            return new Data(sheets, images);
        } catch (Exception e) {
            throw new ApiFailure(400, "Could not parse Excel file.");
        }
    }

    @Override
    public byte[] write(List<Sheet> sheets) {
        try (var workbook = new XSSFWorkbook();
                var bytes = new ByteArrayOutputStream()) {
            for (var spec : sheets) {
                var sheet = workbook.createSheet(spec.name());
                var header = sheet.createRow(0);
                for (int c = 0; c < spec.columns().size(); c++) {
                    header.createCell(c).setCellValue(spec.columns().get(c));
                    int width =
                            spec.widths() != null && c < spec.widths().size()
                                    ? spec.widths().get(c)
                                    : 22;
                    sheet.setColumnWidth(c, Math.min(255, width) * 256);
                }
                int index = 1;
                for (var data : spec.rows()) {
                    var row = sheet.createRow(index++);
                    for (int c = 0; c < spec.columns().size(); c++) {
                        var cell = row.createCell(c);
                        Object value = data.get(spec.columns().get(c));
                        if (value instanceof Number n) cell.setCellValue(n.doubleValue());
                        else if (value instanceof Boolean b) cell.setCellValue(b);
                        else cell.setCellValue(value == null ? "" : String.valueOf(value));
                    }
                }
            }
            workbook.write(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new ApiFailure(500, "Could not write Excel file.");
        }
    }
}
