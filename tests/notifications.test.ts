import { afterEach, describe, expect, it } from "vitest";
import {
  clearNotifications,
  getNotifications,
  markAllRead,
  markNotificationRead,
  notify,
  resetNotifications,
  unreadCount,
} from "../src/core/notifications";

afterEach(() => resetNotifications());

describe("notifications", () => {
  it("starts empty", () => {
    expect(getNotifications()).toEqual([]);
    expect(unreadCount()).toBe(0);
  });

  it("adds newest first and counts unread", () => {
    notify({ title: "One" });
    notify({ title: "Two", tone: "good" });
    expect(getNotifications().map((n) => n.title)).toEqual(["Two", "One"]);
    expect(unreadCount()).toBe(2);
    markAllRead();
    expect(unreadCount()).toBe(0);
    expect(getNotifications()).toHaveLength(2);
  });

  it("deduplicates unread notifications with matching dedupeKey and marks individual items read", () => {
    notify({
      title: "Message from Aurora",
      body: "Hey!",
      dedupeKey: "dm:conv-a",
      target: { page: "friends", tab: "recent", conversationId: "conv-a" },
    });
    notify({
      title: "Message from Aurora",
      body: "Ready?",
      dedupeKey: "dm:conv-a",
      target: { page: "friends", tab: "recent", conversationId: "conv-a" },
    });

    const list = getNotifications();
    expect(list).toHaveLength(1);
    expect(list[0]?.body).toBe("Ready?");
    expect(list[0]?.target).toEqual({ page: "friends", tab: "recent", conversationId: "conv-a" });
    expect(unreadCount()).toBe(1);

    markNotificationRead(list[0]!.id);
    expect(unreadCount()).toBe(0);
  });

  it("keeps only the latest 30 and can be cleared", () => {
    for (let i = 0; i < 40; i++) notify({ title: `n${i}` });
    expect(getNotifications()).toHaveLength(30);
    expect(getNotifications()[0]?.title).toBe("n39");
    clearNotifications();
    expect(getNotifications()).toEqual([]);
  });
});
