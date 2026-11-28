import asyncio
import os
import unittest
from unittest.mock import AsyncMock, MagicMock, patch

from app.main import app, lifespan


def _fake_worker() -> MagicMock:
    worker = MagicMock()
    stop = asyncio.Event()

    async def run_forever() -> None:
        await stop.wait()

    worker.async_run = run_forever
    worker.close = AsyncMock()
    return worker


class InProcessWorkerTests(unittest.IsolatedAsyncioTestCase):
    @patch.dict(os.environ, {"REDIS_URL": "redis://example:6379", "RUN_WORKER_IN_PROCESS": "true"}, clear=False)
    @patch("arq.worker.create_worker")
    @patch("app.main.create_pool", new_callable=AsyncMock)
    async def test_worker_runs_inside_web_process_when_enabled(self, create_pool: AsyncMock, create_worker: MagicMock) -> None:
        pool = AsyncMock()
        create_pool.return_value = pool
        worker = _fake_worker()
        create_worker.return_value = worker

        async with lifespan(app):
            await asyncio.sleep(0)
            create_worker.assert_called_once()
            self.assertFalse(create_worker.call_args.kwargs["handle_signals"])
            self.assertNotIn("redis_pool", create_worker.call_args.kwargs)  # own pool

        worker.close.assert_awaited_once()
        pool.close.assert_awaited_once()

    @patch.dict(os.environ, {"REDIS_URL": "redis://example:6379", "RUN_WORKER_IN_PROCESS": ""}, clear=False)
    @patch("arq.worker.create_worker")
    @patch("app.main.create_pool", new_callable=AsyncMock)
    async def test_worker_not_started_by_default(self, create_pool: AsyncMock, create_worker: MagicMock) -> None:
        create_pool.return_value = AsyncMock()
        async with lifespan(app):
            pass
        create_worker.assert_not_called()

    @patch.dict(os.environ, {"REDIS_URL": "redis://example:6379", "RUN_WORKER_IN_PROCESS": "true"}, clear=False)
    @patch("arq.worker.create_worker")
    @patch("app.main.create_pool", new_callable=AsyncMock)
    async def test_worker_not_started_without_redis(self, create_pool: AsyncMock, create_worker: MagicMock) -> None:
        create_pool.side_effect = OSError("connection refused")
        async with lifespan(app):
            pass
        create_worker.assert_not_called()


if __name__ == "__main__":
    unittest.main()
