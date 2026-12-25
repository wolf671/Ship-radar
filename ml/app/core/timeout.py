import asyncio
import logging

from starlette.responses import JSONResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send

log = logging.getLogger(__name__)


class TimeoutMiddleware:
    """Answers 504 when a request takes too long. `longer` has the paths with their own limit.

    A calculation that already runs in a worker thread cannot be stopped. Its result is dropped.
    """

    def __init__(
        self, app: ASGIApp, seconds: float, longer: dict[str, float] | None = None
    ) -> None:
        self.app = app
        self.seconds = seconds
        self.longer = longer or {}

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        seconds = self.longer.get(scope["path"], self.seconds)
        started = False
        timed_out = False

        async def send_in_time(message: Message) -> None:
            nonlocal started
            if not timed_out:
                started = True
                await send(message)

        task = asyncio.create_task(self.app(scope, receive, send_in_time))
        try:
            done, _ = await asyncio.wait({task}, timeout=seconds)
        except asyncio.CancelledError:
            task.cancel()
            raise
        if done or started:
            await task
            return
        timed_out = True
        task.cancel()
        log.warning(
            "%s %s took longer than %s seconds", scope["method"], scope["path"], self.seconds
        )
        await JSONResponse({"detail": "Timeout"}, status_code=504)(scope, receive, send)
