import React from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { usePlayerWindow } from '@/features/player/window/PlayerWindowContext';
import { playerLookupQueryOptions } from '@/features/player/use-player-lookup';
import { toast } from '@/components/ui/use-toast';
import { describeError } from '@/api/http-error';
import { extractPlayerIdentifier } from '@/features/player/player-lookup';
import { cn } from '@/lib/utils';

interface ClickablePlayerProps {
  children: React.ReactNode;
  playerText: string;
  uuid?: string | undefined;
  className?: string;
}

export function ClickablePlayer({ 
  children, 
  playerText, 
  uuid,
  className,
}: ClickablePlayerProps) {
  const { openPlayerWindow } = usePlayerWindow();
  const queryClient = useQueryClient();
  const { t } = useTranslation();

  const knownUuid = uuid?.trim() ?? '';
  const identifier = knownUuid || extractPlayerIdentifier(playerText);

  const openLookedUpPlayer = async () => {
    try {
      const player = await queryClient.query(playerLookupQueryOptions(identifier));
      if (player === null) {
        toast({ title: t('player.notFound'), variant: 'destructive' });
        return;
      }
      openPlayerWindow(player.uuid, player.username);
    } catch (error) {
      toast({
        title: t('player.notFound'),
        description: describeError(error, t('player.notFoundDesc')),
        variant: 'destructive',
      });
    }
  };

  const handleClick = (e: React.SyntheticEvent) => {
    e.preventDefault();
    e.stopPropagation();

    if (!identifier) return;

    if (knownUuid) {
      openPlayerWindow(knownUuid, playerText);
      return;
    }

    void openLookedUpPlayer();
  };

  if (!identifier) {
    return (
      <span className={cn('inline-flex items-center gap-1 text-muted-foreground', className)}>
        {children}
      </span>
    );
  }

  return (
    <span
      className={cn(
        'cursor-pointer hover:underline text-primary hover:text-primary/80',
        'inline-flex items-center gap-1',
        className
      )}
      onClick={handleClick}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          handleClick(e);
        }
      }}
    >
      {children}
    </span>
  );
}
