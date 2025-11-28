package edu.upc.epsevg.prop.oust.players;

import edu.upc.epsevg.prop.oust.IPlayer;
import edu.upc.epsevg.prop.oust.IAuto;
import edu.upc.epsevg.prop.oust.GameStatus;
import edu.upc.epsevg.prop.oust.PlayerMove;
import edu.upc.epsevg.prop.oust.PlayerType;
import edu.upc.epsevg.prop.oust.SearchType; 
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

/**
 * JugadorImplementat: Agent IA avançat per a Oust.
 * Millores: Move Ordering (Captures primer), gestió de seqüències incompletes i IDS robust.
 */
public class JugadorImplementat implements IPlayer, IAuto {

    private String nom;
    private PlayerType elMeuColor; 

    private long nodesExplorats;
    private boolean esgotatTemps;
    
    // Emmagatzemem la millor seqüència trobada a la iteració anterior (IDS)
    private List<Point> millorSequenciaIDS;
    
    // Variables globals per a la cerca actual
    private List<Point> millorSequenciaArrel;
    private int millorValorArrel;

    // --- Pesos Heurístics ---
    private static final int PES_MATERIAL = 1000;
    private static final int PES_MOBILITAT = 20;
    
    // Constants
    private static final int INFINIT = 1000000000;
    private static final int PUNTUACIO_GUANYADOR = 100000000; 

    public JugadorImplementat(String nom) {
        this.nom = nom;
    }
    
    public JugadorImplementat() {
        this("IA_Catalana_Pro");
    }
    
    @Override
    public void timeout() {
        this.esgotatTemps = true;
    }

    @Override
    public String getName() {
        return "IA_Pro_" + this.nom;
    }

    @Override
    public PlayerMove move(GameStatus s) {
        this.elMeuColor = s.getCurrentPlayer();
        this.nodesExplorats = 0;
        this.esgotatTemps = false;
        
        this.millorSequenciaIDS = null;
        int profunditatActual = 1;
        
        if (s.getMoves().isEmpty()) {
            return null; 
        }

        // --- 1. Aprofundiment Iteratiu (IDS) ---
        while (!esgotatTemps) {
            try {
                this.millorSequenciaArrel = null;
                this.millorValorArrel = -INFINIT;

                // Cridem a la cerca d'arrel
                cercarJugadaArrel(s, new ArrayList<>(), profunditatActual, -INFINIT, INFINIT);
                
                // Si completem la profunditat sense timeout, guardem el resultat
                if (!esgotatTemps && millorSequenciaArrel != null) {
                    millorSequenciaIDS = new ArrayList<>(millorSequenciaArrel);
                    profunditatActual++;
                } else {
                    // Si salta el timeout a mitja cerca però teníem un resultat parcial millor que res
                    if (millorSequenciaIDS == null && millorSequenciaArrel != null) {
                        millorSequenciaIDS = new ArrayList<>(millorSequenciaArrel);
                    }
                    break; 
                }
                
                // Límit de seguretat
                if (profunditatActual > 100) break;
                
            } catch (Exception e) {
                e.printStackTrace();
                break;
            }
        }
        
        // --- 2. Fallback d'Emergència (Si timeout immediat) ---
        if (millorSequenciaIDS == null) {
             List<Point> moviments = s.getMoves();
             millorSequenciaIDS = new ArrayList<>();
             if (!moviments.isEmpty()) {
                 millorSequenciaIDS.add(moviments.get(0));
             }
        }

        // --- 3. Garantia de Legalitat (Completar torns a mitges) ---
        // Verifiquem si la seqüència triada acaba realment el torn
        GameStatus simulacio = new GameStatus(s);
        boolean seqValida = true;
        
        for (Point p : millorSequenciaIDS) {
            if (!simulacio.getMoves().contains(p)) { seqValida = false; break; }
            simulacio.placeStone(p);
        }

        // Si després de moure encara és el meu torn (era captura i falta seguir), completem ràpid
        if (!seqValida || simulacio.getCurrentPlayer() == this.elMeuColor) {
            millorSequenciaIDS = completarMovimentRapid(s, millorSequenciaIDS);
        }

        // --- 4. Sortida de dades (La línia que demanaves) ---
        // System.out.println("Nodes: " + nodesExplorats + " | Profunditat: " + (profunditatActual - 1));

        return new PlayerMove(millorSequenciaIDS, nodesExplorats, profunditatActual - 1, SearchType.MINIMAX);
    }

    /**
     * Completa una seqüència de moviments que s'ha quedat a mitges per timeout.
     */
    private List<Point> completarMovimentRapid(GameStatus estatOriginal, List<Point> camiParcial) {
        GameStatus aux = new GameStatus(estatOriginal);
        List<Point> camiComplet = new ArrayList<>();
        
        // Re-apliquem el camí parcial conegut
        if (camiParcial != null) {
            for (Point p : camiParcial) {
                if (aux.getMoves().contains(p)) {
                    aux.placeStone(p);
                    camiComplet.add(p);
                } else break; 
            }
        }
        
        // Continuem agafant el primer moviment disponible fins canviar de torn
        while (aux.getCurrentPlayer() == this.elMeuColor && !aux.isGameOver()) {
            List<Point> moviments = aux.getMoves();
            if (moviments.isEmpty()) break;
            
            Point p = moviments.get(0); 
            aux.placeStone(p);
            camiComplet.add(p);
        }
        return camiComplet;
    }

    /**
     * Cerca a l'arrel amb Move Ordering.
     */
    private void cercarJugadaArrel(GameStatus estatActual, List<Point> camiActual, int profunditat, int alpha, int beta) {
        if (esgotatTemps) return;

        List<Point> moviments = estatActual.getMoves();
        // Ordenem: Captures primer (molt important per l'eficiència)
        moviments = ordenarMoviments(estatActual, moviments);

        for (Point p : moviments) {
            GameStatus fill = new GameStatus(estatActual);
            fill.placeStone(p);
            
            List<Point> nouCami = new ArrayList<>(camiActual);
            nouCami.add(p);

            // Si el torn continua, seguim a la mateixa profunditat
            if (fill.getCurrentPlayer() == estatActual.getCurrentPlayer()) {
                cercarJugadaArrel(fill, nouCami, profunditat, alpha, beta);
            } else {
                // Torn acabat, avaluem amb Minimax normal
                int valor = minimax(fill, profunditat - 1, alpha, beta);

                if (valor > millorValorArrel) {
                    millorValorArrel = valor;
                    millorSequenciaArrel = nouCami;
                }
                
                alpha = Math.max(alpha, valor);
            }
            if (esgotatTemps) return;
        }
    }

    /**
     * Minimax amb Move Ordering i gestió de torns múltiples.
     */
    private int minimax(GameStatus s, int profunditat, int alpha, int beta) {
        if (esgotatTemps) return 0; 
        nodesExplorats++;

        if (s.isGameOver()) {
            return evaluarTerminal(s, profunditat);
        }

        if (profunditat <= 0) {
            return evaluarHeuristica(s);
        }

        PlayerType jugadorActual = s.getCurrentPlayer();
        boolean esMax = (jugadorActual == this.elMeuColor);
        List<Point> moviments = s.getMoves();

        if (moviments.isEmpty()) return evaluarHeuristica(s); 

        // Optimització: Només ordenem si estem en profunditats altes per estalviar temps
        if (profunditat > 1) {
            moviments = ordenarMoviments(s, moviments);
        }

        int millorValorLocal = esMax ? -INFINIT : INFINIT;

        for (Point p : moviments) {
            GameStatus fill = new GameStatus(s);
            fill.placeStone(p);
            
            int valor;
            if (fill.getCurrentPlayer() == jugadorActual) {
                // Mateix torn (captura) -> Mantenim profunditat
                valor = minimax(fill, profunditat, alpha, beta);
            } else {
                // Canvi de torn -> Restem profunditat
                valor = minimax(fill, profunditat - 1, alpha, beta);
            }

            if (esMax) {
                millorValorLocal = Math.max(millorValorLocal, valor);
                alpha = Math.max(alpha, millorValorLocal);
                if (beta <= alpha) break; 
            } else {
                millorValorLocal = Math.min(millorValorLocal, valor);
                beta = Math.min(beta, millorValorLocal);
                if (beta <= alpha) break; 
            }
        }
        return millorValorLocal;
    }

    /**
     * Ordena els moviments posant primer els que generen captures (mantenen el torn).
     */
    private List<Point> ordenarMoviments(GameStatus estat, List<Point> moviments) {
        if (moviments.size() <= 1) return moviments;

        List<Point> captures = new ArrayList<>();
        List<Point> normals = new ArrayList<>();

        for (Point p : moviments) {
            GameStatus test = new GameStatus(estat);
            test.placeStone(p);
            if (test.getCurrentPlayer() == estat.getCurrentPlayer()) {
                captures.add(p);
            } else {
                normals.add(p);
            }
        }
        captures.addAll(normals);
        return captures;
    }

    private int evaluarTerminal(GameStatus s, int profunditat) {
        PlayerType guanyador = s.GetWinner(); 
        if (guanyador == this.elMeuColor) {
            return PUNTUACIO_GUANYADOR + profunditat; 
        } else if (guanyador == null) { 
            return 0; 
        } else {
            return -PUNTUACIO_GUANYADOR - profunditat; 
        }
    }

    private int evaluarHeuristica(GameStatus s) {
        int laMevaPuntuacio = comptarPeces(s, this.elMeuColor);
        int puntuacioRival = comptarPeces(s, obtenirRival(this.elMeuColor)); 
        
        // Kill Killer: Si deixem al rival sense peces, guanyem
        if (puntuacioRival == 0) return PUNTUACIO_GUANYADOR;

        int diferenciaMaterial = (laMevaPuntuacio - puntuacioRival);
        
        // Mobilitat: Quants més moviments, millor (evita Zugzwang i dona opcions)
        int mobilitat = s.getMoves().size(); 
        int bonusMobilitat = (s.getCurrentPlayer() == this.elMeuColor) ? mobilitat : -mobilitat;

        return (diferenciaMaterial * PES_MATERIAL) + (bonusMobilitat * PES_MOBILITAT);
    }

    private int comptarPeces(GameStatus s, PlayerType jugador) {
        int count = 0;
        int n = s.getSize(); // Assumim que getSize existeix
        for (int i = 0; i < 2 * n - 1; i++) {
            int jStart = Math.max((i - n) + 1, 0);
            int jEnd = Math.min(n + i, 2 * n - 1);
            for (int j = jStart; j < jEnd; j++) {
                if (s.getColor(i, j) == jugador) count++;
            }
        }
        return count;
    }

    private PlayerType obtenirRival(PlayerType p) {
        return (p == PlayerType.PLAYER1) ? PlayerType.PLAYER2 : PlayerType.PLAYER1;
    }
}