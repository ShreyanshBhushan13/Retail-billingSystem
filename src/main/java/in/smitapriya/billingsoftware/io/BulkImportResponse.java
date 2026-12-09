package in.smitapriya.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class BulkImportResponse {
    private int importedCount;
    private int skippedCount;
    private List<String> errors;
}
