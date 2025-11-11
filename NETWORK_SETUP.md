# Running Bully Algorithm Across Multiple Computers

## Setup Instructions

### Step 1: Find IP Addresses

On each computer, find its local network IP address:

**macOS/Linux:**

```bash
ifconfig | grep "inet " | grep -v 127.0.0.1
# or
hostname -I
```

**Windows:**

```cmd
ipconfig
```

Look for IP addresses like `192.168.1.X` or `10.0.0.X`

### Step 2: Update Scripts

Edit the scripts for each PC and replace the IP addresses with your actual network IPs:

- `run_pc1.sh` - for the first computer
- `run_pc2.sh` - for the second computer
- `run_pc3.sh` - for the third computer

Open each script and update the IP addresses (marked with `← Change this`).

### Step 3: Copy Files to Each Computer

**On PC1:**

1. Copy `Bully.class`, `ProcessInfo.class`, `Server.class`, `ClientHandler.class`
2. Copy `run_pc1.sh`

**On PC2:**

1. Copy `Bully.class`, `ProcessInfo.class`, `Server.class`, `ClientHandler.class`
2. Copy `run_pc2.sh`

**On PC3:**

1. Copy `Bully.class`, `ProcessInfo.class`, `Server.class`, `ClientHandler.class`
2. Copy `run_pc3.sh`

### Step 4: Configure Firewalls

Each computer must allow incoming connections on ports 5001-5003.

**macOS:**

```bash
# System Settings → Network → Firewall → Options
# Allow incoming connections for Java
```

**Linux:**

```bash
sudo ufw allow 5001:5003/tcp
```

**Windows:**

```powershell
# Windows Firewall → Allow an app → Add Java
```

### Step 5: Test Connectivity

Before running Bully, verify PCs can reach each other:

**From PC1, test connection to PC2:**

```bash
ping 192.168.1.101  # Use PC2's actual IP
```

**Test port connectivity:**

```bash
nc -zv 192.168.1.101 5002
```

### Step 6: Run the Processes

**Important:** Start all processes within a few seconds of each other!

**On PC1:**

```bash
./run_pc1.sh
```

**On PC2:**

```bash
./run_pc2.sh
```

**On PC3:**

```bash
./run_pc3.sh
```

### Expected Behavior

1. All processes start and listen on their ports
2. After 5 seconds, all initiate elections
3. Process 3 (highest ID) should become coordinator
4. Processes 1 and 2 accept Process 3 as coordinator

### Troubleshooting

**"Connection refused"**

- Target process not running yet
- Start all processes quickly

**"No route to host"**

- Check firewall settings
- Verify IP addresses with `ping`
- Ensure all PCs on same network/subnet

**"Failed to send message"**

- Double-check IP addresses in scripts
- Make sure you're NOT using `localhost` for remote PCs
- Verify ports are not already in use: `netstat -an | grep 5001`

### Manual Run (Without Scripts)

If you prefer to run manually, use this format:

```bash
java Bully <myID> <myIP> <myPort> <peer1ID> <peer1IP> <peer1Port> <peer2ID> <peer2IP> <peer2Port>
```

**Example for 3 PCs with IPs 192.168.1.100, 192.168.1.101, 192.168.1.102:**

PC1:

```bash
java Bully 1 192.168.1.100 5001 2 192.168.1.101 5002 3 192.168.1.102 5003
```

PC2:

```bash
java Bully 2 192.168.1.101 5002 1 192.168.1.100 5001 3 192.168.1.102 5003
```

PC3:

```bash
java Bully 3 192.168.1.102 5003 1 192.168.1.100 5001 2 192.168.1.101 5002
```

## Notes

- All PCs must be on the same local network
- The algorithm uses TCP sockets (not UDP)
- Default election timeout is 3 seconds
- Process with highest ID will always become coordinator
