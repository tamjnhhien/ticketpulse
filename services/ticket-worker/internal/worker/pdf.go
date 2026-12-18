package worker

import (
	"bytes"
	"fmt"
	"time"

	"github.com/go-pdf/fpdf"
)

type ticketDocument struct {
	EventName  string
	TicketCode string
	UserEmail  string
	OrderID    string
	PaidAt     time.Time
	Index      int
	Total      int
}

// renderTicketPDF builds a one-page A5 ticket. Dates are pinned to PaidAt and catalogs are
// sorted (fpdf otherwise follows Go map order), so a retry produces byte-identical output.
func renderTicketPDF(doc ticketDocument) ([]byte, error) {
	pdf := fpdf.New("P", "mm", "A5", "")
	pdf.SetCatalogSort(true)
	pdf.SetCreationDate(doc.PaidAt)
	pdf.SetModificationDate(doc.PaidAt)
	pdf.SetTitle("TicketPulse "+doc.TicketCode, true)
	pdf.SetAuthor("TicketPulse", true)
	// Core fonts are cp1252; characters outside it (e.g. Vietnamese diacritics) need an embedded UTF-8 font.
	tr := pdf.UnicodeTranslatorFromDescriptor("")

	pdf.AddPage()
	pdf.SetFillColor(30, 41, 59)
	pdf.Rect(0, 0, 148, 28, "F")
	pdf.SetTextColor(255, 255, 255)
	pdf.SetFont("Helvetica", "B", 22)
	pdf.SetXY(12, 9)
	pdf.Cell(0, 10, "TicketPulse")

	pdf.SetTextColor(15, 23, 42)
	pdf.SetXY(12, 38)
	pdf.SetFont("Helvetica", "B", 16)
	pdf.MultiCell(124, 8, tr(doc.EventName), "", "L", false)
	pdf.Ln(4)

	rows := [][2]string{
		{"Ticket code", doc.TicketCode},
		{"Ticket", fmt.Sprintf("%d of %d", doc.Index, doc.Total)},
		{"Buyer", doc.UserEmail},
		{"Order ID", doc.OrderID},
		{"Paid at", doc.PaidAt.UTC().Format("2006-01-02 15:04:05 MST")},
	}
	for _, row := range rows {
		pdf.SetX(12)
		pdf.SetFont("Helvetica", "", 10)
		pdf.SetTextColor(100, 116, 139)
		pdf.CellFormat(30, 8, row[0], "", 0, "L", false, 0, "")
		pdf.SetFont("Helvetica", "B", 11)
		pdf.SetTextColor(15, 23, 42)
		pdf.CellFormat(94, 8, tr(row[1]), "", 1, "L", false, 0, "")
	}

	pdf.SetXY(12, 120)
	pdf.SetFont("Courier", "B", 20)
	pdf.CellFormat(124, 16, doc.TicketCode, "1", 1, "C", false, 0, "")
	pdf.SetX(12)
	pdf.SetFont("Helvetica", "", 8)
	pdf.SetTextColor(100, 116, 139)
	pdf.CellFormat(124, 8, "Present this code at the venue entrance.", "", 1, "C", false, 0, "")

	var buf bytes.Buffer
	if err := pdf.Output(&buf); err != nil {
		return nil, fmt.Errorf("render pdf %s: %w", doc.TicketCode, err)
	}
	return buf.Bytes(), nil
}
