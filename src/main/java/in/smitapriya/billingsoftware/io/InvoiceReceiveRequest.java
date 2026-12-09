package in.smitapriya.billingsoftware.io;

import lombok.Data;
import java.util.List;

@Data
public class InvoiceReceiveRequest {
    private String supplierName;
    private String invoiceNumber;
    private List<StockReceiptLine> lines;
}
