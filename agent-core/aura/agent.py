"""Minimal resumable agent core (standard library only).

llm(messages) returns {"type": "final", "content": str}
or {"type": "tool_call", "name": str, "arguments": dict}.
"""
import hashlib
import json
import sqlite3
import time
import uuid
from dataclasses import dataclass
from typing import Any, Callable


@dataclass(frozen=True)
class Tool:
    name: str
    handler: Callable[..., Any]
    sensitive: bool = False


def digest(name: str, args: dict) -> str:
    raw = json.dumps([name, args], sort_keys=True, ensure_ascii=False)
    return hashlib.sha256(raw.encode()).hexdigest()


class Approvals:
    def __init__(self, path: str = ":memory:", clock=time.time):
        self.db = sqlite3.connect(path, isolation_level=None)
        self.clock = clock
        self.db.execute(
            "CREATE TABLE IF NOT EXISTS approvals("
            "id TEXT PRIMARY KEY, hash TEXT, expires REAL, status TEXT)"
        )

    def create(self, name: str, args: dict, ttl: int = 600) -> str:
        request_id = str(uuid.uuid4())
        self.db.execute(
            "INSERT INTO approvals VALUES(?,?,?, 'pending')",
            (request_id, digest(name, args), self.clock() + ttl),
        )
        return request_id

    def decide(self, request_id: str, approve: bool) -> bool:
        cursor = self.db.execute(
            "UPDATE approvals SET status=? WHERE id=? AND status='pending' AND expires>?",
            ("approved" if approve else "rejected", request_id, self.clock()),
        )
        return cursor.rowcount == 1

    def claim(self, request_id: str, name: str, args: dict) -> bool:
        """Atomically consume an approval for exactly this action."""
        cursor = self.db.execute(
            "UPDATE approvals SET status='used' "
            "WHERE id=? AND status='approved' AND hash=? AND expires>?",
            (request_id, digest(name, args), self.clock()),
        )
        return cursor.rowcount == 1


class Agent:
    def __init__(self, llm, approvals: Approvals, max_steps: int = 6):
        self.llm = llm
        self.approvals = approvals
        self.max_steps = max_steps
        self.tools: dict[str, Tool] = {}

    def register(self, tool: Tool) -> None:
        if tool.name in self.tools:
            raise ValueError("duplicate tool")
        self.tools[tool.name] = tool

    def start(self, prompt: str) -> dict:
        return self._loop({"messages": [{"role": "user", "content": prompt}], "steps": 0})

    def resume(self, state: dict) -> dict:
        state = dict(state)
        request_id = state.pop("request_id")
        name, args = state.pop("call")
        if self.approvals.claim(request_id, name, args):
            self._record(state, name, self._execute(name, args))
        else:
            self._record(state, name, {"status": "denied"})
        return self._loop(state)

    def _loop(self, state: dict) -> dict:
        while state["steps"] < self.max_steps:
            state["steps"] += 1
            reply = self.llm(state["messages"])
            if reply.get("type") == "final":
                return {"status": "done", "content": reply.get("content", "")}
            name, args = reply.get("name"), reply.get("arguments", {})
            if reply.get("type") != "tool_call" or not isinstance(args, dict):
                return {"status": "failed", "content": "invalid model response"}
            tool = self.tools.get(name)
            if tool is None:
                self._record(state, name, {"status": "blocked"})
            elif tool.sensitive:
                request_id = self.approvals.create(name, args)
                pending = dict(state, request_id=request_id, call=[name, args])
                return {"status": "waiting", "request_id": request_id, "state": pending}
            else:
                self._record(state, name, self._execute(name, args))
        return {"status": "failed", "content": "step limit reached"}

    def _execute(self, name: str, args: dict) -> dict:
        try:
            return {"status": "success", "result": self.tools[name].handler(**args)}
        except Exception:
            return {"status": "error"}

    @staticmethod
    def _record(state: dict, name, result: dict) -> None:
        content = json.dumps(result, ensure_ascii=False, default=str)
        state["messages"].append({"role": "tool", "name": name, "content": content})
