#!/bin/zsh

# Configuration for running Process 3 on PC3
# Update these IP addresses to match your network setup

MY_ID=3
MY_IP="192.168.1.102"  # ← Change this to PC3's actual IP
MY_PORT=5003

# Other processes in the network
PEER1_ID=1
PEER1_IP="192.168.1.100"  # ← Change this to PC1's actual IP
PEER1_PORT=5001

PEER2_ID=2
PEER2_IP="192.168.1.101"  # ← Change this to PC2's actual IP
PEER2_PORT=5002

echo "========================================="
echo "Starting Bully Process $MY_ID"
echo "My IP: $MY_IP:$MY_PORT"
echo "Peers: P$PEER1_ID ($PEER1_IP:$PEER1_PORT), P$PEER2_ID ($PEER2_IP:$PEER2_PORT)"
echo "========================================="

java Bully $MY_ID $MY_IP $MY_PORT \
     $PEER1_ID $PEER1_IP $PEER1_PORT \
     $PEER2_ID $PEER2_IP $PEER2_PORT
