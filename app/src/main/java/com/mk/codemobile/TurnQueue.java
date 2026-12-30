package com.mk.codemobile;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Maquina de estados do turno do Copiloto + fila de mensagens (1.3.3).
 *
 * Bug que isto mata (provado no POCO, 2026-12-28): turno travado
 * esperando comando do Termux que nunca volta; mensagens seguintes
 * caiam na fila e nunca saiam, nem apos cancelar. Causas no codigo
 * antigo: (a) fila drenava UMA mensagem e, se ela era tratada local
 * (slash/compilar/cacar/sem chave), o resto ficava preso para sempre;
 * (b) limpeza forcada do cancelar liberava aiBusy e a fila enviava,
 * mas a thread antiga continuava viva e o finally dela desligava o
 * aiBusy do turno NOVO (sem guarda de geracao); (c) cancelar nao
 * invalidava a geracao, entao a thread antiga via aiStopRequested
 * voltar a false no turno novo e seguia esperando/executando.
 *
 * Regras:
 * - beginTurn() abre geracao nova (RUNNING) e devolve o numero dela.
 * - finish(gen) so fecha se gen for a geracao atual em RUNNING;
 *   finally de thread velha (gen antiga) e ignorado.
 * - cancel() invalida a geracao na hora (CANCELLING): thread antiga
 *   percebe pela geracao mesmo se um turno novo limpar a flag de stop.
 * - forceIdle(cancelGen) libera a UI/fila apos o cancelar sem esperar
 *   a thread antiga; finishStaleDuringCancel(genVelha) faz o mesmo
 *   quando a thread antiga finalmente sai.
 * - pollIfIdle() so entrega mensagem com estado IDLE; quem drena
 *   deve repetir ate a fila esvaziar ou um turno comecar de verdade.
 * Classe pura, sem Android: testavel em run-tests.sh.
 */
public final class TurnQueue {
    public static final int IDLE = 0;
    public static final int RUNNING = 1;
    public static final int CANCELLING = 2;

    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private int state = IDLE;
    private int generation = 0;

    /** Abre um turno novo e devolve a geracao dele. */
    public synchronized int beginTurn() {
        generation++;
        state = RUNNING;
        return generation;
    }

    public synchronized int generation() { return generation; }
    public synchronized int state() { return state; }
    public synchronized boolean isIdle() { return state == IDLE; }
    public synchronized boolean isRunning() { return state == RUNNING; }

    /** Esta geracao ainda e o turno vigente (nao cancelada/velha)? */
    public synchronized boolean isCurrent(int gen) {
        return gen == generation && state == RUNNING;
    }

    public synchronized void enqueue(String msg) {
        if (msg != null && !msg.trim().isEmpty()) queue.addLast(msg);
    }

    public synchronized int size() { return queue.size(); }
    public synchronized boolean isEmpty() { return queue.isEmpty(); }

    public synchronized String peek() { return queue.peekFirst(); }

    public synchronized List<String> snapshot() {
        return new ArrayList<>(queue);
    }

    /** Remove o item da fila (chip: descartar). */
    public synchronized String removeAt(int index) {
        if (index < 0 || index >= queue.size()) return null;
        List<String> all = new ArrayList<>(queue);
        String removed = all.remove(index);
        queue.clear();
        queue.addAll(all);
        return removed;
    }

    public synchronized void clear() { queue.clear(); }

    /**
     * Fecha o turno se gen for a geracao atual. Retorna true se
     * fechou (quem chamou deve drenar a fila); false se era thread
     * velha/cancelada (nao mexer no estado do turno novo).
     */
    public synchronized boolean finish(int gen) {
        if (gen != generation || state != RUNNING) return false;
        state = IDLE;
        return true;
    }

    /**
     * Cancela o turno vigente: invalida a geracao imediatamente.
     * Devolve a geracao do cancelamento (para forceIdle) ou -1 se
     * nao havia turno rodando.
     */
    public synchronized int cancel() {
        if (state != RUNNING) return -1;
        generation++;
        state = CANCELLING;
        return generation;
    }

    /**
     * Liberacao forcada apos cancelar (teto de poucos segundos):
     * volta a IDLE para a fila andar mesmo com a thread antiga
     * ainda presa. So vale para o cancelamento indicado.
     */
    public synchronized boolean forceIdle(int cancelGen) {
        if (state != CANCELLING || cancelGen != generation) return false;
        state = IDLE;
        return true;
    }

    /**
     * A thread do turno cancelado finalmente saiu: se ainda estamos
     * em CANCELLING, libera na hora (sem esperar o teto).
     */
    public synchronized boolean finishStaleDuringCancel(int gen) {
        if (state != CANCELLING || gen >= generation) return false;
        state = IDLE;
        return true;
    }

    /** Proxima mensagem da fila, somente com o turno livre. */
    public synchronized String pollIfIdle() {
        if (state != IDLE) return null;
        return queue.pollFirst();
    }

    /**
     * Reabertura do app: nenhum turno sobrevive ao processo, entao
     * qualquer estado "trabalhando" restaurado e fantasma. Volta a
     * IDLE mantendo a fila (mensagens salvas podem ser reenviadas).
     */
    public synchronized void resetGhost() {
        generation++;
        state = IDLE;
    }
}
