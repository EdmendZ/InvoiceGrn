# AU Test Data (Web + Local)

## Sources
- Australian invoice template images (public):
  - `https://www.inv24.com/au/tpl/`
  - Downloaded from `components/Misc/download/templates/au/images/...`
- GRN sample:
  - `GRN_2026_643669_original.pdf` (local export sample)

## Folders
- `testdata/invoices/thumbnails/` — 40 AU invoice thumbnail images (smaller)
- `testdata/invoices/fullsize/` — 40 AU invoice full-size images
- `testdata/invoices/curated/` — curated invoice image set
- `testdata/invoices/web-crawled/photos/` — web collected invoice photos
- `testdata/grn/web/` — web GRN images
- `testdata/results/` — extraction / benchmark result files
- `testdata/au-web-grn/` — GRN sample files
- `testdata/extract-results/` — extraction responses (initial run)
- `testdata/extract-results-full/` — extraction summary on full-size set

## Quick test
```bash
curl -X POST "http://127.0.0.1:8080/api/extract-fields" \
  -F "file=@testdata/invoices/fullsize/advance_invoice_template_au_xls.jpg" \
  -F "doc_type=invoice" \
  -F "ocr_engine=tesseract"

curl -X POST "http://127.0.0.1:8080/api/extract-fields" \
  -F "file=@testdata/au-web-grn/GRN_2026_643669_original.pdf" \
  -F "doc_type=grn" \
  -F "ocr_engine=tesseract"
```
