package in.hisabkitab.billingsoftware.io;

import lombok.Data;
import java.util.List;

@Data
public class StockTransferRequest {
    private String destinationStoreCode;
    private String notes;
    private List<Line> lines;

    @Data
    public static class Line {
        private String sourceItemId;
        private Integer quantity;
    }
}
