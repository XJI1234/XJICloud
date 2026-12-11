-- Preserve the exact request for reconciliation after an ambiguous create response.
ALTER TABLE training_jobs ADD COLUMN IF NOT EXISTS dispatch_request_snapshot TEXT;
