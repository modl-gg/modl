import React, { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ArrowUpRight, Loader2, AlertCircle } from 'lucide-react';
import { Button } from '@/components/ui/Button';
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
  showIcon?: boolean;
  variant?: 'text' | 'button';
  size?: 'sm' | 'md' | 'lg';
}

export function ClickablePlayer({ 
  children, 
  playerText, 
  uuid,
  className,
  showIcon = false,
  variant = 'text',
  size = 'md'
}: ClickablePlayerProps) {
  const [isLookingUp, setIsLookingUp] = useState(false);
  const [lookupFailed, setLookupFailed] = useState(false);
  const { openPlayerWindow } = usePlayerWindow();
  const queryClient = useQueryClient();
  const { t } = useTranslation();

  const knownUuid = uuid?.trim() ?? '';
  const identifier = knownUuid || extractPlayerIdentifier(playerText);

  const openLookedUpPlayer = async () => {
    try {
      const player = await queryClient.query(playerLookupQueryOptions(identifier));
      if (player === null) {
        setLookupFailed(true);
        toast({ title: t('player.notFound'), variant: 'destructive' });
        return;
      }
      setLookupFailed(false);
      openPlayerWindow(player.uuid, player.username);
    } catch (error) {
      setLookupFailed(true);
      toast({
        title: t('player.notFound'),
        description: describeError(error, t('player.notFoundDesc')),
        variant: 'destructive',
      });
    } finally {
      setIsLookingUp(false);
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

    setIsLookingUp(true);
    void openLookedUpPlayer();
  };

  if (variant === 'button') {
    return (
      <Button
        variant="ghost"
        size={size === 'sm' ? 'sm' : 'default'}
        className={cn('h-auto p-1 hover:bg-muted/50', className)}
        onClick={handleClick}
        disabled={!identifier || isLookingUp}
      >
        {children}
        {showIcon && (
          <span className="ml-1">
            {isLookingUp ? (
              <Loader2 className="h-3 w-3 animate-spin" />
            ) : lookupFailed ? (
              <AlertCircle className="h-3 w-3 text-destructive-text" />
            ) : (
              <ArrowUpRight className="h-3 w-3" />
            )}
          </span>
        )}
      </Button>
    );
  }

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
      {showIcon && (
        <span className="inline-flex items-center">
          {isLookingUp ? (
            <Loader2 className="h-3 w-3 animate-spin ml-1" />
          ) : lookupFailed ? (
            <AlertCircle className="h-3 w-3 text-destructive-text ml-1" />
          ) : (
            <ArrowUpRight className="h-3 w-3 ml-1" />
          )}
        </span>
      )}
    </span>
  );
}
