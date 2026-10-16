package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.background.BackgroundJob;
import ddns.wadosm.footprint.export.ImportService;
import ddns.wadosm.footprint.export.ImportService.ImportFile;
import ddns.wadosm.footprint.export.ImportService.ImportResult;
import ddns.wadosm.footprint.export.ReparseService;
import ddns.wadosm.footprint.export.ReparseService.ReparseResult;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Post;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Import of the official export from the server's import directory, and reparsing of stored payloads. Neither sends
 * anything to Strava.
 */
@Controller("/api")
@ExecuteOn(TaskExecutors.BLOCKING)
@RequiredArgsConstructor
public class ImportController {

    private final ImportService importService;
    private final ReparseService reparseService;

    @Get("/import")
    public ImportView importStatus() {
        return new ImportView(importService.files(), importService.status());
    }

    @Post("/import")
    public HttpResponse<?> startImport(@Body ImportRequest request) {
        try {
            return importService.start(request.file(), request.deleteAfter())
                    ? HttpResponse.accepted().body(importStatus())
                    : HttpResponse.status(HttpStatus.CONFLICT).body(Problem.of("Import już trwa"));
        } catch (IllegalArgumentException e) {
            return HttpResponse.badRequest(Problem.of(e.getMessage()));
        }
    }

    @Get("/reparse")
    public BackgroundJob.Status<ReparseResult> reparseStatus() {
        return reparseService.status();
    }

    @Post("/reparse")
    public HttpResponse<?> startReparse() {
        return reparseService.start()
                ? HttpResponse.accepted().body(reparseService.status())
                : HttpResponse.status(HttpStatus.CONFLICT).body(Problem.of("Ponowne parsowanie już trwa"));
    }

    @Serdeable
    public record ImportRequest(String file, boolean deleteAfter) {
    }

    @Serdeable
    public record ImportView(List<ImportFile> files, BackgroundJob.Status<ImportResult> status) {
    }
}
