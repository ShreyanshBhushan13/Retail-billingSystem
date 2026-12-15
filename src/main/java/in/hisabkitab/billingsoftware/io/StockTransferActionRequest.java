package in.hisabkitab.billingsoftware.io;

import lombok.Data;
import java.util.List;

@Data
public class StockTransferActionRequest {
    private List<Line> lines;
    private String notes;

    @Data
    public static class Line {
        private Long lineId;
        private String destinationItemId;
        private Integer receivedQuantity;
    }
}
