class IngestionError(Exception):
    """A document cannot be indexed. ``reason`` is shown to staff (no stack traces, README contract
    document.processing.results); ``retryable`` tells whether resubmitting may help."""

    def __init__(self, reason: str, retryable: bool = False):
        super().__init__(reason)
        self.reason = reason
        self.retryable = retryable
