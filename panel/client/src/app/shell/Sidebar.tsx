import { useEffect, useEffectEvent, useId, useRef, useState, type KeyboardEvent as ReactKeyboardEvent, type ReactNode } from "react";
import { Link, useLocation } from "wouter";
import { useTranslation } from "react-i18next";
import { noop } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/Tooltip";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { BrandLogo } from "@/app/BrandLogo";
import { PlayerHead } from "@/features/player/PlayerHead";
import { PlayerSearchFailure } from "@/features/player/PlayerSearchFailure";
import { usePlayerWindow } from "@/features/player/window/PlayerWindowContext";
import { usePunishmentLookup } from "@/features/player/use-player-lookup";
import { usePermissions } from "@/app/session/use-permissions";
import { usePlayerSearch, type PlayerSearch } from "@/app/use-data";
import { useRecentPlayerSearches } from "@/features/player/use-recent-player-searches";
import { recentPunishmentsQuery, recentTicketsQuery } from "@/features/dashboard/dashboard";
import { ticketsQuery } from "@/features/ticket/tickets";
import { punishmentTypesQuery } from "@/features/punishment/punishments";
import { queryClient } from "@/api/query-client";
import { isNavPathActive } from "@/app/routes/nav-active";
import { dashboardFeedAccess, type DashboardFeedAccess } from "@/app/session/permissions";
import type { PanelNavId } from "@/app/routes/panel-nav";
import { isPlayerOnline, recentPlayerOf, type RecentPlayer } from "@/features/player/recent-player-searches";
import { cn } from "@/lib/utils";
import { SourceCodeLink } from "../SourceCodeLink";
import { usePanelNavItems } from "./use-panel-nav-items";

const VISIBLE_RECENT_SEARCHES = 5;
const CLOSE_DELAY_MS = 300;
const CLOSE_ANIMATION_MS = 100;
const NAV_ITEM_HEIGHT_PX = 56;
const NAV_PADDING_PX = 16;
const MIN_SIDEBAR_HEIGHT_PX = 200;
const PUNISHMENT_ID_PREFIX = "#";

function prefetchRouteData(id: PanelNavId, dashboardFeeds: DashboardFeedAccess, canPrefetchPunishmentTypes: boolean) {
  switch (id) {
    case "home":
      if (dashboardFeeds.tickets) queryClient.query(recentTicketsQuery(3)).catch(noop);
      if (dashboardFeeds.punishments) queryClient.query(recentPunishmentsQuery(5)).catch(noop);
      return;
    case "tickets":
      queryClient.query(ticketsQuery()).catch(noop);
      return;
    case "settings":
      if (canPrefetchPunishmentTypes) queryClient.query(punishmentTypesQuery()).catch(noop);
      return;
    case "lookup":
    case "audit":
      return;
  }
}

function SectionLabel({ children }: { children: ReactNode }) {
  return <div className="mb-2 px-2 py-1 text-xs text-muted-foreground">{children}</div>;
}

function PlayerResult({ player, isOnline, onSelect }: {
  player: RecentPlayer;
  isOnline?: boolean;
  onSelect: (player: RecentPlayer) => void;
}) {
  const { t } = useTranslation();
  return (
    <Button variant="ghost" className="mb-1 h-auto w-full justify-start px-3 py-2 text-xs" onClick={() => { onSelect(player); }}>
      <PlayerHead uuid={player.uuid} />
      <div className="flex min-w-0 flex-col items-start">
        <span className="max-w-full truncate font-medium">{player.username || t("search.unknown")}</span>
        {isOnline !== undefined && (
          <span className="text-[10px] text-muted-foreground">{isOnline ? t("search.online") : t("search.offline")}</span>
        )}
      </div>
    </Button>
  );
}

function LookupSpinner() {
  return (
    <div className="flex items-center justify-center py-8">
      <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" />
    </div>
  );
}

function RecentLookups({ players, onSelect }: { players: readonly RecentPlayer[]; onSelect: (player: RecentPlayer) => void }) {
  const { t } = useTranslation();
  if (players.length === 0) return null;
  return (
    <>
      <SectionLabel>{t("search.recentSearches")}</SectionLabel>
      {players.map((player) => <PlayerResult key={player.uuid} player={player} onSelect={onSelect} />)}
    </>
  );
}

function PlayerLookupResults({ search, query, recentPlayers, onSelect }: {
  search: PlayerSearch;
  query: string;
  recentPlayers: readonly RecentPlayer[];
  onSelect: (player: RecentPlayer) => void;
}) {
  const { t } = useTranslation();
  switch (search.state) {
    case "inactive":
      return <RecentLookups players={recentPlayers} onSelect={onSelect} />;
    case "pending":
      return <LookupSpinner />;
    case "failed":
      return <PlayerSearchFailure onRetry={search.retry} className="text-xs" />;
    case "settled":
      return search.players.length === 0 ? (
        <div className="py-3 text-center text-xs text-muted-foreground">{t("search.noPlayersFound", { query })}</div>
      ) : (
        <>
          <SectionLabel>{t("search.playersFound")}</SectionLabel>
          {search.players.map((player) => (
            <PlayerResult key={player.uuid} player={recentPlayerOf(player)} isOnline={isPlayerOnline(player)} onSelect={onSelect} />
          ))}
        </>
      );
  }
}

function PunishmentLookupResults({ punishmentId, onOpen }: { punishmentId: string; onOpen: (playerUuid: string, punishmentId: string) => void }) {
  const { t } = useTranslation();
  const lookup = usePunishmentLookup(punishmentId);

  if (punishmentId === "") {
    return (
      <div className="rounded border border-muted/20 bg-muted/10 px-3 py-3 text-center text-xs text-muted-foreground">
        {t("search.enterPunishmentId")}
      </div>
    );
  }
  if (lookup.isLoadingError) return <PlayerSearchFailure onRetry={() => { void lookup.refetch(); }} className="text-xs" />;
  if (lookup.data === undefined) return <LookupSpinner />;

  const { found, lookedUpId } = lookup.data;
  if (found === null) {
    return (
      <div className="mb-3">
        <SectionLabel>{t("search.punishmentLookup")}</SectionLabel>
        <div className="rounded border border-destructive/20 bg-destructive/10 px-3 py-3 text-center text-xs text-destructive-text">
          {t("search.punishmentNotFound", { id: lookedUpId })}
        </div>
      </div>
    );
  }
  return (
    <div className="mb-3">
      <SectionLabel>{t("search.punishmentFound")}</SectionLabel>
      <Button
        variant="ghost"
        className="mb-1 h-auto w-full justify-start border border-primary/20 bg-primary/10 px-3 py-3 text-xs hover:bg-primary/20"
        onClick={() => { onOpen(found.playerUuid, found.punishment.id); }}
      >
        <div className="flex w-full flex-col items-start">
          <span className="font-medium text-primary">{found.playerUsername || found.playerUuid || t("player.unknownPlayer")}</span>
          <span className="text-[10px] font-medium text-primary">{t("pages.lookup.punishmentIdLabel", { id: found.punishment.id })}</span>
        </div>
      </Button>
    </div>
  );
}

type LookupPanelPhase = "closed" | "open" | "closing";
type LookupPanelMode = "preview" | "pinned";

function isInside(element: HTMLElement | null, target: EventTarget | null): boolean {
  return element !== null && target instanceof Node && element.contains(target);
}

function useLookupPanel() {
  const [phase, setPhase] = useState<LookupPanelPhase>("closed");
  const [mode, setMode] = useState<LookupPanelMode>("preview");
  const [query, setQuery] = useState("");
  const [focusRequest, setFocusRequest] = useState(0);
  const timerRef = useRef<number | null>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const panelId = useId();
  const isOpen = phase !== "closed";

  const cancelTimer = () => {
    if (timerRef.current === null) return;
    clearTimeout(timerRef.current);
    timerRef.current = null;
  };

  const schedule = (delayMs: number, action: () => void) => {
    cancelTimer();
    timerRef.current = window.setTimeout(() => {
      timerRef.current = null;
      action();
    }, delayMs);
  };

  const close = () => {
    if (!isOpen) return;
    setPhase("closing");
    schedule(CLOSE_ANIMATION_MS, () => {
      setPhase("closed");
      setMode("preview");
      setQuery("");
    });
  };

  const openPinned = () => {
    cancelTimer();
    setPhase("open");
    setMode("pinned");
    setFocusRequest((request) => request + 1);
  };

  const toggle = () => {
    if (phase === "open" && mode === "pinned") close();
    else openPinned();
  };

  const preview = () => {
    cancelTimer();
    if (phase !== "open") setPhase("open");
  };

  const isEngaged = () => mode === "pinned" || query !== "" || document.activeElement === inputRef.current;

  const leave = () => {
    if (!isOpen || isEngaged()) return;
    schedule(CLOSE_DELAY_MS, close);
  };

  const closeOnEscape = (event: ReactKeyboardEvent) => {
    if (event.key !== "Escape" || !isOpen) return;
    event.stopPropagation();
    close();
    triggerRef.current?.focus();
  };

  useEffect(() => {
    if (focusRequest > 0) inputRef.current?.focus();
  }, [focusRequest]);

  const closeOutside = useEffectEvent((target: EventTarget | null) => {
    if (isInside(triggerRef.current, target) || isInside(panelRef.current, target)) return;
    close();
  });
  useEffect(() => {
    if (!isOpen) return undefined;
    const closeOnOutsidePointer = (event: PointerEvent) => { closeOutside(event.target); };
    document.addEventListener("pointerdown", closeOnOutsidePointer);
    return () => { document.removeEventListener("pointerdown", closeOnOutsidePointer); };
  }, [isOpen]);

  useEffect(() => () => {
    if (timerRef.current !== null) clearTimeout(timerRef.current);
  }, []);

  return {
    isOpen,
    isClosing: phase === "closing",
    query,
    setQuery,
    panelId,
    triggerRef,
    panelRef,
    inputRef,
    toggle,
    preview,
    leave,
    close,
    closeOnEscape,
  };
}

function navItemStyle(isActive: boolean) {
  return {
    variant: isActive ? "secondary" : "ghost",
    size: "icon",
    className: cn("h-10 w-full", isActive && "bg-sidebar-primary/10 text-sidebar-primary hover:bg-sidebar-primary/20"),
  } as const;
}

const Sidebar = ({ showSourceLink }: { showSourceLink: boolean }) => {
  const { t } = useTranslation();
  const { openPlayerWindow, openPlayerPunishment } = usePlayerWindow();
  const [location] = useLocation();
  const { userPermissions, canLoadSettingsData } = usePermissions();
  const [recentSearches, rememberPlayer] = useRecentPlayerSearches();
  const lookup = useLookupPanel();

  const trimmedQuery = lookup.query.trim();
  const isPunishmentLookup = trimmedQuery.startsWith(PUNISHMENT_ID_PREFIX);
  const playerSearch = usePlayerSearch(isPunishmentLookup ? "" : lookup.query);
  const recentPlayers = recentSearches.slice(0, VISIBLE_RECENT_SEARCHES).map(({ player }) => player);

  const selectPlayer = (player: RecentPlayer) => {
    if (player.uuid === "") return;
    rememberPlayer(player);
    openPlayerWindow(player.uuid, player.username);
    lookup.close();
  };

  const openPunishment = (playerUuid: string, punishmentId: string) => {
    openPlayerPunishment(playerUuid, punishmentId);
    lookup.close();
  };

  const visibleNavItems = usePanelNavItems();
  const sidebarHeight = Math.max(MIN_SIDEBAR_HEIGHT_PX, visibleNavItems.length * NAV_ITEM_HEIGHT_PX + NAV_PADDING_PX);

  return (
    <>
      <div className={cn("fixed left-4 top-1/4 ml-4", lookup.isOpen ? "z-50" : "z-40")}>
        <div
          className="mb-3 w-16 rounded-2xl border border-sidebar-border/50 bg-sidebar/90 p-2 shadow-card-elevated transition-all duration-200 hover:bg-sidebar/95 hover:shadow-card-elevated"
          style={{ backdropFilter: "blur(12px)" }}
        >
          <BrandLogo icon="panel" wordmarkClassName="flex h-12 w-12 items-center justify-center text-sm" imageClassName="w-12 h-12 object-contain rounded-xl" />
        </div>

        <div className="flex">
          <aside
            className="h-auto w-16 overflow-hidden rounded-2xl border border-sidebar-border/50 bg-sidebar/90 shadow-card-elevated"
            style={{ backdropFilter: "blur(12px)", height: `${String(sidebarHeight)}px` }}
          >
            <nav className="w-16 p-2 py-4">
              <ul className="space-y-4">
                {visibleNavItems.map((item) => {
                  const isActive = isNavPathActive(item.path, location);
                  return (
                    <li key={item.id}>
                      <Tooltip>
                        <TooltipTrigger asChild>
                          {item.id === "lookup" ? (
                            <Button
                              ref={lookup.triggerRef}
                              {...navItemStyle(isActive || lookup.isOpen)}
                              aria-label={item.label}
                              aria-expanded={lookup.isOpen}
                              aria-controls={lookup.isOpen ? lookup.panelId : undefined}
                              onClick={lookup.toggle}
                              onKeyDown={lookup.closeOnEscape}
                              onMouseEnter={lookup.preview}
                              onMouseLeave={lookup.leave}
                            >
                              {item.icon}
                            </Button>
                          ) : (
                            <Button asChild {...navItemStyle(isActive)}>
                              <Link
                                href={item.path}
                                aria-label={item.label}
                                aria-current={isActive ? "page" : undefined}
                                onClick={lookup.close}
                                onMouseEnter={() => {
                                  prefetchRouteData(item.id, dashboardFeedAccess(userPermissions), canLoadSettingsData("punishmentTypes"));
                                }}
                              >
                                {item.icon}
                              </Link>
                            </Button>
                          )}
                        </TooltipTrigger>
                        <TooltipContent side="right">{item.label}</TooltipContent>
                      </Tooltip>
                    </li>
                  );
                })}
              </ul>
            </nav>
          </aside>

          {lookup.isOpen && (
            <div
              ref={lookup.panelRef}
              id={lookup.panelId}
              className={cn(
                "ml-2 overflow-hidden rounded-2xl border border-sidebar-border/50 bg-sidebar/90 shadow-card-elevated",
                lookup.isClosing ? "animate-slide-left" : "animate-slide-right",
              )}
              style={{ backdropFilter: "blur(12px)", height: `${String(sidebarHeight)}px` }}
              onMouseEnter={lookup.preview}
              onMouseLeave={lookup.leave}
              onKeyDown={lookup.closeOnEscape}
            >
              <div className="flex h-full w-[240px] flex-col p-3 pt-4">
                <Input
                  ref={lookup.inputRef}
                  placeholder={t("search.searchPlayers")}
                  aria-label={t("search.searchPlayers")}
                  className="mb-2 h-9 w-full rounded-md border border-sidebar-border bg-background/90 px-3 text-sm"
                  value={lookup.query}
                  onChange={(event) => { lookup.setQuery(event.target.value); }}
                />
                <div className="mb-3 px-1 text-xs text-muted-foreground">{t("search.searchPunishmentIds")}</div>
                <div className="flex-1 overflow-y-auto pr-1">
                  {isPunishmentLookup ? (
                    <PunishmentLookupResults punishmentId={trimmedQuery.slice(PUNISHMENT_ID_PREFIX.length)} onOpen={openPunishment} />
                  ) : (
                    <PlayerLookupResults search={playerSearch} query={trimmedQuery} recentPlayers={recentPlayers} onSelect={selectPlayer} />
                  )}
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
      {showSourceLink && <SourceCodeLink className="fixed bottom-4 left-8 z-40 w-16 justify-center" />}
    </>
  );
};

export default Sidebar;
