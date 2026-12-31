# FleetFlow customer knowledge base

These ten English customer guides describe the simulated delivery experience through Stage 9.10A. This README is for maintainers. Exclude it from retrieval.

## Import scope

Use only the reviewed files listed below. Keep evaluation questions, internal documentation, customer records, secrets and future features outside the corpus. Review additions before expanding this list.

- getting-started/account.md
- getting-started/service-area.md
- deliveries/booking.md
- deliveries/recipients.md
- deliveries/delivery-status.md
- deliveries/tracking.md
- pricing/pricing-policy.md
- pricing/estimated-delivery.md
- support/common-issues.md
- support/frequently-asked-questions.md

## Authoring and review

Use UTF-8 Markdown. Follow [the pricing example](pricing/pricing-policy.md). Keep the six YAML fields. Use a unique, stable lowercase kebab-case document_id matching the file stem, category matching the parent folder, audience customer, language en and a positive integer version starting at 1. Match the single H1 to title.

Write one self-contained answer per H2. Preserve the title and section heading for retrieval and citation. Keep headings stable and unique within a document. Review related FAQs when changing a rule. Increment the version for published content changes and rerun relevant evaluation cases after reimport.

Check customer screens and service rules before publication. Pricing examples assume the default USD rates in Order Service. Verify deployed rates before using these examples. The assistant may explain the pending cancellation screen. It has no authority to cancel orders, report live positions or invent refund terms.

The Markdown files are source material. Import, embeddings and automated retrieval checks are future work.
