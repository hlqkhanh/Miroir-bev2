package com.miroir.infrastructure.catalog;

import static com.miroir.domain.shared.Values.*;
import static org.junit.jupiter.api.Assertions.*;

import com.miroir.application.catalog.WorkbookPort;
import com.miroir.application.shared.ApiFailure;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;

class PoiWorkbookAdapterTest {
    private final PoiWorkbookAdapter adapter = new PoiWorkbookAdapter();

    @Test
    void preservesCostFitColumnsAndTreatsFormulaLikeNamesAsText() throws Exception {
        var columns = List.of("name", "price", "costPrice", "chest", "sku");
        byte[] data =
                adapter.write(
                        List.of(
                                new WorkbookPort.Sheet(
                                        "Products",
                                        columns,
                                        List.of(
                                                m(
                                                        "name",
                                                        "=HYPERLINK(\"https://invalid.test\")",
                                                        "price",
                                                        200000,
                                                        "costPrice",
                                                        50000,
                                                        "chest",
                                                        104.5,
                                                        "sku",
                                                        "0000123")),
                                        null)));
        var row = adapter.read(data).sheets().get("Products").getFirst();
        assertEquals("50000", row.get("costPrice"));
        assertEquals("104.5", row.get("chest"));
        assertEquals("0000123", row.get("sku"));
        try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(data))) {
            assertEquals(
                    org.apache.poi.ss.usermodel.CellType.STRING,
                    workbook.getSheetAt(0).getRow(1).getCell(0).getCellType());
        }
    }

    @Test
    void readsCachedFormulaAndRightmostEmbeddedImageUsingExcelRowNumbers() throws Exception {
        byte[] left =
                Base64.getDecoder()
                        .decode(
                                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jPmcAAAAASUVORK5CYII=");
        byte[] right = left.clone();
        right[right.length - 1] ^= 1;
        try (var workbook = new XSSFWorkbook();
                var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Products");
            sheet.createRow(0).createCell(0).setCellValue("price");
            sheet.createRow(1).createCell(0).setCellFormula("100000*2");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            var drawing = sheet.createDrawingPatriarch();
            for (int col : List.of(1, 4)) {
                var anchor = new XSSFClientAnchor();
                anchor.setRow1(1);
                anchor.setCol1(col);
                drawing.createPicture(
                        anchor,
                        workbook.addPicture(col == 1 ? left : right, Workbook.PICTURE_TYPE_PNG));
            }
            workbook.write(output);
            var data = adapter.read(output.toByteArray());
            assertEquals("200000", data.sheets().get("Products").getFirst().get("price"));
            assertArrayEquals(right, data.images().get(2).bytes());
            assertEquals("image/png", data.images().get(2).contentType());
        }
    }

    @Test
    void rejectsCorruptWorkbookAsClientError() {
        assertEquals(
                400,
                assertThrows(ApiFailure.class, () -> adapter.read(new byte[] {1, 2, 3})).status());
    }
}
